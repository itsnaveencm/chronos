package com.thakku.assistant.memory

import android.content.Context
import com.thakku.assistant.data.local.MemoryEntity
import com.thakku.assistant.data.local.ThakkuDao
import com.thakku.assistant.data.local.ThakkuDatabase
import kotlinx.coroutines.flow.Flow
import java.util.UUID

enum class MemoryBoundary(val identifier: String, val label: String) {
    GLOBAL("GLOBAL", "Global User Context"),
    WHATSAPP("WHATSAPP", "WhatsApp Contact Context"),
    TELEGRAM_BOT("TELEGRAM_BOT", "Telegram Bot Context"),
    TELEGRAM_USER("TELEGRAM_USER", "Telegram Personal Context"),
    LOCAL_ONLY("LOCAL_ONLY", "Local Session Only")
}

enum class MemoryCategory(val label: String) {
    ABOUT_ME("About Me"),
    PREFERENCES("Preferences & Instructions"),
    PROJECTS("Projects & Ongoing Work"),
    SAVED_FACTS("Saved Facts"),
    TASK_MEMORY("Task & Scheduling Memory"),
    INTEGRATION_CONTEXT("Integration Specific"),
    SENSITIVE("Sensitive (Approved)")
}

data class ScoredMemory(
    val memory: MemoryEntity,
    val score: Float
)

class HybridMemoryManager(
    private val context: Context,
    private val dao: ThakkuDao = ThakkuDatabase.getDatabase(context).thakkuDao()
) {
    // Regex patterns for credentials and sensitive data that must NEVER be stored automatically
    private val sensitivePatterns = listOf(
        Regex("(?i)(password|passwd|pwd|passcode|pin)\\s*[:=]\\s*\\S+"),
        Regex("(?i)(api[_-]?key|secret[_-]?key|token|auth[_-]?token)\\s*[:=]\\s*\\S+"),
        Regex("(?i)(bot[_-]?token|bearer)\\s+[A-Za-z0-9_\\-\\.]+"),
        Regex("\\b[0-9]{4}[ -]?[0-9]{4}[ -]?[0-9]{4}[ -]?[0-9]{4}\\b"), // Credit card
        Regex("\\b[0-9]{3}-[0-9]{2}-[0-9]{4}\\b") // SSN
    )

    fun observeAllMemories(): Flow<List<MemoryEntity>> = dao.observeAllMemories()

    fun observeMemoriesByBoundary(boundary: String): Flow<List<MemoryEntity>> =
        dao.observeMemoriesByBoundary(boundary)

    /**
     * Proposes saving a memory into the hybrid bank.
     * Evaluates whether the content contains prohibited credentials or requires explicit approval.
     */
    suspend fun recordMemory(
        content: String,
        category: MemoryCategory,
        sourceContext: String,
        contextBoundary: MemoryBoundary = MemoryBoundary.GLOBAL,
        sourceId: String = "",
        isExplicitUserAction: Boolean = false,
        confidence: Float = 1.0f
    ): Result<MemoryEntity> {
        val trimmed = content.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("Memory content cannot be blank"))
        }

        // 1. Prohibit credentials/passwords from ever entering memory bank
        for (pattern in sensitivePatterns) {
            if (pattern.containsMatchIn(trimmed)) {
                return Result.failure(SecurityException("Blocked: Content matches sensitive credential pattern."))
            }
        }

        // 2. Determine sensitivity and approval requirements
        val isSensitive = category == MemoryCategory.SENSITIVE ||
                trimmed.contains("private", ignoreCase = true) ||
                trimmed.contains("confidential", ignoreCase = true) ||
                trimmed.contains("financial", ignoreCase = true)

        if (isSensitive && !isExplicitUserAction) {
            return Result.failure(IllegalStateException("Sensitive facts require explicit human approval before recording."))
        }

        val entity = MemoryEntity(
            id = UUID.randomUUID().toString(),
            category = category.label,
            content = trimmed,
            sourceContext = sourceContext,
            createdAt = System.currentTimeMillis(),
            contextBoundary = contextBoundary.identifier,
            sourceId = sourceId,
            confidence = confidence.coerceIn(0.1f, 1.0f),
            isSensitive = isSensitive,
            requiresApproval = isSensitive && !isExplicitUserAction,
            lastAccessedAt = System.currentTimeMillis()
        )

        dao.insertMemory(entity)
        return Result.success(entity)
    }

    /**
     * Retrieves relevant memories for a prompt within an authorized context boundary.
     * Guarantees strict boundary isolation (e.g. WhatsApp will never receive Telegram Personal memories).
     */
    suspend fun retrieveRelevantMemories(
        query: String,
        contextBoundary: MemoryBoundary,
        sourceId: String = "",
        limit: Int = 5
    ): List<MemoryEntity> {
        val candidates = if (sourceId.isNotBlank()) {
            dao.getMemoriesForContext(contextBoundary.identifier, sourceId)
        } else {
            dao.getMemoriesForBoundary(contextBoundary.identifier)
        }

        if (candidates.isEmpty()) return emptyList()

        val queryTerms = query.lowercase()
            .split(" ", ",", ".", "?", "!", "\n", "\t")
            .filter { it.length > 2 }

        val scored = candidates.map { mem ->
            var score = 0.5f // base score
            val memContent = mem.content.lowercase()
            val memSource = mem.sourceContext.lowercase()

            for (term in queryTerms) {
                if (memContent.contains(term)) score += 2.0f
                if (memSource.contains(term)) score += 1.0f
            }

            // Recency boost (up to +1.0 for memories created in last 7 days)
            val ageDays = (System.currentTimeMillis() - mem.createdAt) / (1000f * 60 * 60 * 24)
            if (ageDays < 7f) {
                score += (7f - ageDays) / 7f
            }

            // Boundary match bonus
            if (mem.contextBoundary == contextBoundary.identifier) {
                score += 1.5f
            }

            ScoredMemory(mem, score * mem.confidence)
        }

        val topMemories = scored
            .filter { it.score > 0.8f }
            .sortedByDescending { it.score }
            .take(limit)
            .map { it.memory }

        // Touch lastAccessedAt for retrieved memories
        for (m in topMemories) {
            dao.markMemoryAccessed(m.id)
        }

        return topMemories
    }

    suspend fun deleteMemory(id: String) {
        dao.deleteMemory(id)
    }

    suspend fun deleteMemoriesForSource(sourceId: String) {
        if (sourceId.isNotBlank()) {
            dao.deleteMemoriesForSource(sourceId)
        }
    }

    companion object {
        @Volatile
        private var instance: HybridMemoryManager? = null

        fun getInstance(context: Context): HybridMemoryManager {
            return instance ?: synchronized(this) {
                instance ?: HybridMemoryManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
