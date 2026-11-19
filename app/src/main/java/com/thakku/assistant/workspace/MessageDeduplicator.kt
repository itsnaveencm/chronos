package com.thakku.assistant.workspace

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.util.Collections

class MessageDeduplicator(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("chronos_message_dedup", Context.MODE_PRIVATE)

    // In-memory cache for fast microsecond checks
    private val memoryCache = Collections.synchronizedMap(
        object : LinkedHashMap<String, Long>(50, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean {
                return size > 100
            }
        }
    )

    private fun hashKey(sender: String, messageText: String): String {
        val input = "${sender.trim().lowercase()}::${messageText.trim()}"
        return try {
            val md = MessageDigest.getInstance("MD5")
            val bytes = md.digest(input.toByteArray())
            bytes.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            input.hashCode().toString()
        }
    }

    /**
     * Checks if a message is a duplicate within [windowMs].
     * If not duplicate, records the message timestamp and returns false.
     * If duplicate, returns true.
     */
    @Synchronized
    fun isDuplicateAndRecord(sender: String, messageText: String, windowMs: Long = 6000L): Boolean {
        val key = hashKey(sender, messageText)
        val now = System.currentTimeMillis()

        // 1. Check in-memory cache
        val memLast = memoryCache[key]
        if (memLast != null && now - memLast < windowMs) {
            return true
        }

        // 2. Check persistent disk cache (for process death recovery)
        val diskLast = prefs.getLong(key, 0L)
        if (diskLast > 0L && now - diskLast < windowMs) {
            memoryCache[key] = diskLast
            return true
        }

        // Record timestamp in both layers
        memoryCache[key] = now
        prefs.edit().putLong(key, now).apply()
        return false
    }
}
