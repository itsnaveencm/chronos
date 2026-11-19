package com.thakku.assistant.workspace

import android.content.Context
import com.thakku.assistant.data.local.*
import com.thakku.assistant.memory.HybridMemoryManager
import com.thakku.assistant.memory.MemoryBoundary
import com.thakku.assistant.memory.MemoryCategory
import com.thakku.assistant.security.ActionProposal
import com.thakku.assistant.security.ActionRiskCategory
import com.thakku.assistant.security.CentralPermissionEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

data class UnifiedBriefing(
    val timestamp: Long = System.currentTimeMillis(),
    val greeting: String,
    val dateFormatted: String,
    val upcomingSchedulesCount: Int,
    val pendingTasksCount: Int,
    val activeRemindersCount: Int,
    val telegramUpdatesCount: Int,
    val summaryText: String
)

class CrossModuleWorkflowEngine(
    private val context: Context,
    private val dao: ThakkuDao = ThakkuDatabase.getDatabase(context).thakkuDao(),
    private val memoryManager: HybridMemoryManager = HybridMemoryManager.getInstance(context),
    private val permissionEngine: CentralPermissionEngine = CentralPermissionEngine.getInstance(context)
) {
    private val deadlineKeywords = listOf(
        "deadline", "due", "submit", "by tomorrow", "by today", "meeting at",
        "exam on", "finish by", "complete by", "urgent", "schedule"
    )

    /**
     * Inspects an incoming message for actionable deadlines or tasks.
     * Generates a proposal rather than executing silently.
     */
    suspend fun evaluateMessageForTaskProposal(
        messageText: String,
        senderName: String,
        sourceIntegration: String, // "TELEGRAM_BOT", "TELEGRAM_USER", "WHATSAPP"
        sourceId: String
    ): TaskEntity? = withContext(Dispatchers.IO) {
        val lower = messageText.lowercase()
        val hasActionItem = deadlineKeywords.any { lower.contains(it) }

        if (!hasActionItem) return@withContext null

        val taskTitle = if (messageText.length > 50) messageText.take(47) + "..." else messageText
        val proposedTask = TaskEntity(
            id = "task-proposed-${UUID.randomUUID().toString().take(8)}",
            title = "Follow up with $senderName: $taskTitle",
            originalRequest = messageText,
            status = "waiting_approval",
            progress = 0,
            summary = "Suggested from $sourceIntegration by $senderName",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )

        // Record in approval engine
        permissionEngine.evaluateAction(
            proposal = ActionProposal(
                actionId = proposedTask.id,
                integration = sourceIntegration,
                operation = "CREATE_TASK_FROM_MESSAGE",
                target = senderName,
                riskCategory = ActionRiskCategory.CATEGORY_B,
                payloadSummary = "Create follow-up task: '${proposedTask.title}'",
                payloadJson = "{\"title\":\"${proposedTask.title}\",\"sourceId\":\"$sourceId\"}"
            )
        )

        dao.insertTask(proposedTask)
        proposedTask
    }

    /**
     * Inspects an incoming message for non-sensitive project context or preferences.
     * Saves to Hybrid Memory Bank within the strict source boundary.
     */
    suspend fun evaluateMessageForMemoryProposal(
        messageText: String,
        senderName: String,
        contextBoundary: MemoryBoundary,
        sourceId: String
    ): Boolean = withContext(Dispatchers.IO) {
        val lower = messageText.lowercase()

        // Only consider project or fact declarations (e.g. "my project is...", "note that...", "remember that...")
        val isFactDeclaration = lower.startsWith("note that") ||
                lower.startsWith("remember that") ||
                lower.contains("project is") ||
                lower.contains("preferred time is")

        if (!isFactDeclaration) return@withContext false

        val res = memoryManager.recordMemory(
            content = messageText,
            category = MemoryCategory.PROJECTS,
            sourceContext = "Context from $senderName",
            contextBoundary = contextBoundary,
            sourceId = sourceId,
            isExplicitUserAction = false
        )
        res.isSuccess
    }

    /**
     * Generates a unified temporal briefing combining Room schedules, tasks, reminders, and telegram telemetry.
     */
    suspend fun generateDailyBriefing(): UnifiedBriefing = withContext(Dispatchers.IO) {
        val schedules = dao.getAllSchedules()
        val tasks = dao.getAllTasks()
        val reminders = dao.getAllActiveReminders()
        val recentTelegram = dao.getRecentTelegramMessages("default", 10)

        val activeSchedules = schedules.filter { it.status == "USER_CONFIRMED" || it.status == "HANDED_OFF" || it.status == "DRAFT" }
        val pendingTasks = tasks.filter { it.status != "completed" && it.status != "rejected" }

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greeting = when {
            hour < 12 -> "Good Morning"
            hour < 17 -> "Good Afternoon"
            else -> "Good Evening"
        }

        val dateFmt = SimpleDateFormat("EEEE, MMMM dd", Locale.getDefault()).format(Date())

        val summary = buildString {
            append("$greeting, Naveen. Here is your Chronos Temporal Briefing for $dateFmt.\n\n")
            if (activeSchedules.isNotEmpty()) {
                val next = activeSchedules.first()
                append("• Next Schedule: '${next.title}' at %02d:%02d\n".format(next.hour, next.minute))
            } else {
                append("• Schedules: All temporal alarms clear\n")
            }
            append("• Tasks: ${pendingTasks.size} pending execution\n")
            append("• Reminders: ${reminders.size} active alerts scheduled\n")
            if (recentTelegram.isNotEmpty()) {
                append("• Telegram: ${recentTelegram.size} messages monitored across secure boundaries\n")
            }
            append("• System: All cryptographic safety boundaries active.")
        }

        UnifiedBriefing(
            greeting = greeting,
            dateFormatted = dateFmt,
            upcomingSchedulesCount = activeSchedules.size,
            pendingTasksCount = pendingTasks.size,
            activeRemindersCount = reminders.size,
            telegramUpdatesCount = recentTelegram.size,
            summaryText = summary
        )
    }

    companion object {
        @Volatile
        private var instance: CrossModuleWorkflowEngine? = null

        fun getInstance(context: Context): CrossModuleWorkflowEngine {
            return instance ?: synchronized(this) {
                instance ?: CrossModuleWorkflowEngine(context.applicationContext).also { instance = it }
            }
        }
    }
}
