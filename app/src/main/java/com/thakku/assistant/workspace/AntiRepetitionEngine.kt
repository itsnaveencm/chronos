package com.thakku.assistant.workspace

import android.util.Log
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "AntiRepetitionEngine"

class AntiRepetitionEngine {

    // Contact name -> list of last 20 messages: Pair(sender, text)
    private val contactHistories = ConcurrentHashMap<String, MutableList<Pair<String, String>>>()

    private val BANNED_REPETITIVE_STARTERS = listOf(
        "vishesham entha",
        "enthokkeyundu",
        "enthokke und",
        "entha paripadi",
        "sugam alle",
        "entha cheyyunne",
        "pinne entha"
    )

    fun recordMessage(contactName: String, sender: String, text: String) {
        val cleanContact = contactName.trim().lowercase()
        val list = contactHistories.getOrPut(cleanContact) { mutableListOf() }
        synchronized(list) {
            list.add(sender to text)
            while (list.size > 25) {
                list.removeAt(0)
            }
        }
    }

    fun getRecentHistory(contactName: String, limit: Int = 20): List<Pair<String, String>> {
        val cleanContact = contactName.trim().lowercase()
        val list = contactHistories[cleanContact] ?: return emptyList()
        synchronized(list) {
            return list.takeLast(limit).toList()
        }
    }

    /**
     * Checks if the candidate bot reply is repetitive compared to recent bot replies.
     * Returns true if the message is repetitive and should be suppressed or rewritten.
     */
    fun isRepetitive(contactName: String, candidateReply: String): Boolean {
        val cleanContact = contactName.trim().lowercase()
        val history = getRecentHistory(cleanContact, limit = 10)
        val cleanCandidate = cleanReply(candidateReply).lowercase()

        val recentBotMessages = history
            .filter { it.first.contains("Thakku", ignoreCase = true) || it.first.contains("Bot", ignoreCase = true) || it.second.startsWith("🤖") }
            .map { cleanReply(it.second).lowercase() }

        if (recentBotMessages.isEmpty()) return false

        // 1. Exact or near-exact match with any of the last 4 bot messages
        val last4 = recentBotMessages.takeLast(4)
        for (prev in last4) {
            if (prev == cleanCandidate) {
                Log.w(TAG, "Exact duplicate suppressed for $contactName: $candidateReply")
                return true
            }
            // Check word similarity (Jaccard)
            val sim = calculateSimilarity(prev, cleanCandidate)
            if (sim > 0.70f) {
                Log.w(TAG, "High semantic similarity ($sim) duplicate suppressed for $contactName")
                return true
            }
        }

        // 2. Check if asking a banned repetitive question when recently asked
        for (banned in BANNED_REPETITIVE_STARTERS) {
            if (cleanCandidate.contains(banned)) {
                val alreadyAsked = recentBotMessages.takeLast(6).any { it.contains(banned) }
                if (alreadyAsked) {
                    Log.w(TAG, "Repetitive question '$banned' suppressed for $contactName")
                    return true
                }
            }
        }

        // 3. Question check: avoid consecutive bot questions
        val lastBotMsg = recentBotMessages.lastOrNull()
        if (lastBotMsg != null && lastBotMsg.contains("?") && cleanCandidate.contains("?")) {
            // Consecutive question detected!
            Log.d(TAG, "Consecutive question detected in reply to $contactName.")
        }

        return false
    }

    private fun cleanReply(text: String): String {
        return text.replace(Regex("""^[🤖:\s]+"""), "")
            .replace(Regex("""[^\w\s]"""), "")
            .trim()
    }

    private fun calculateSimilarity(s1: String, s2: String): Float {
        val words1 = s1.split("\\s+".toRegex()).filter { it.length > 2 }.toSet()
        val words2 = s2.split("\\s+".toRegex()).filter { it.length > 2 }.toSet()
        if (words1.isEmpty() || words2.isEmpty()) return 0f
        val intersection = words1.intersect(words2).size
        val union = words1.union(words2).size
        return if (union == 0) 0f else intersection.toFloat() / union.toFloat()
    }

    // Contact name -> Pair(lastIncomingText, timestamp)
    private val lastIncomingMap = ConcurrentHashMap<String, Pair<String, Long>>()

    fun isDuplicateIncoming(contactName: String, text: String): Boolean {
        val cleanContact = contactName.trim().lowercase()
        val cleanText = text.trim()
        val last = lastIncomingMap[cleanContact]
        val now = System.currentTimeMillis()
        if (last != null && last.first == cleanText && (now - last.second) < 5000L) {
            return true
        }
        lastIncomingMap[cleanContact] = cleanText to now
        return false
    }

    fun isRepetitiveResponse(contactName: String, candidateReply: String): Boolean {
        return isRepetitive(contactName, candidateReply)
    }
}
