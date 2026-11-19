package com.thakku.assistant.workspace

import android.content.Context
import android.util.Log
import com.thakku.assistant.background.BackgroundTaskScheduler
import com.thakku.assistant.data.local.ReminderEntity
import com.thakku.assistant.data.local.ThakkuDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

private const val TAG = "ReminderManager"

data class ReminderParseResult(
    val success: Boolean,
    val reminder: ReminderEntity? = null,
    val confirmationMessage: String
)

class ReminderManager(private val context: Context) {
    private val dao = ThakkuDatabase.getDatabase(context).thakkuDao()
    private val timeZone = TimeZone.getTimeZone("Asia/Kolkata")

    suspend fun parseAndCreateReminder(contactName: String, rawText: String): ReminderParseResult = withContext(Dispatchers.IO) {
        val lower = rawText.lowercase().trim()

        // 1. Extract Description
        var description = rawText
            .replace(Regex("""(?i)\b(remind\s+(me|him|her|naveen)?\s*(to|about)?|set\s+a?\s*reminder\s*(to|for)?|reminder\s*:?|ormippikku|ormippikkane|ormapputhanam|ormappikkanam|enne\s+orma\s+peduthanam|enne\s+ormippikkanam)\b"""), "")
            .replace(Regex("""(?i)\b(naale|innu|ravile|vaikittu|vaikitt|raathri|uchakku|\d+\s*manikku|\d+\s*am|\d+\s*pm)\b"""), "")
            .replace(Regex("""(?i)\s+\bat\b\s*$"""), "")
            .trim()
            .removePrefix(":")
            .removePrefix("-")
            .trim()

        if (description.isBlank()) {
            description = "General Reminder"
        }

        // 2. Parse Date & Time in Asia/Kolkata
        val cal = Calendar.getInstance(timeZone)
        val now = cal.timeInMillis

        var isTomorrow = lower.contains("naale") || lower.contains("tomorrow")
        var hour = 9 // default 9 AM
        var minute = 0

        // Parse hour
        val hourMatch = Regex("""\b(\d{1,2})\s*(?:manikku|mani|am|pm|o'clock)?\b""").find(lower)
        if (hourMatch != null) {
            val parsedHour = hourMatch.groupValues[1].toIntOrNull() ?: 9
            val isPM = lower.contains("pm") || lower.contains("vaikitt") || lower.contains("raathri") || lower.contains("uchakku")
            hour = when {
                isPM && parsedHour < 12 -> parsedHour + 12
                !isPM && parsedHour == 12 && (lower.contains("am") || lower.contains("raathri")) -> 0
                else -> parsedHour
            }
        } else if (lower.contains("ravile") || lower.contains("morning")) {
            hour = 8
        } else if (lower.contains("uchakku") || lower.contains("afternoon")) {
            hour = 13
        } else if (lower.contains("vaikitt") || lower.contains("evening")) {
            hour = 17
        } else if (lower.contains("raathri") || lower.contains("night")) {
            hour = 20
        }

        // Check relative offset like "10 minutes kazhinju"
        val minOffsetMatch = Regex("""\b(\d+)\s*(?:minutes?|min)\s*(?:kazhinju|after)?\b""").find(lower)
        if (minOffsetMatch != null) {
            val mins = minOffsetMatch.groupValues[1].toIntOrNull() ?: 10
            cal.add(Calendar.MINUTE, mins)
        } else {
            if (isTomorrow) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
            cal.set(Calendar.HOUR_OF_DAY, hour)
            cal.set(Calendar.MINUTE, minute)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)

            // If time is already in the past today, schedule for tomorrow
            if (cal.timeInMillis <= now && !isTomorrow) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                isTomorrow = true
            }
        }

        val targetEpoch = cal.timeInMillis

        // Prevent immediate duplicates
        val existingActive = dao.getActiveRemindersForContact(contactName)
        val duplicate = existingActive.find {
            it.description.equals(description, ignoreCase = true) && Math.abs(it.scheduledEpochMs - targetEpoch) < 5 * 60 * 1000L
        }
        if (duplicate != null) {
            return@withContext ReminderParseResult(
                success = true,
                reminder = duplicate,
                confirmationMessage = "🤖: Machu, ee reminder already set cheythittund: ${duplicate.description}"
            )
        }

        val reminderId = "remind-" + UUID.randomUUID().toString().take(8)
        val entity = ReminderEntity(
            id = reminderId,
            contactId = contactName,
            description = description,
            scheduledEpochMs = targetEpoch,
            timezone = "Asia/Kolkata",
            createdAt = System.currentTimeMillis(),
            status = "active",
            requestingContact = contactName
        )

        dao.insertReminder(entity)
        Log.i(TAG, "Saved reminder for $contactName at $targetEpoch: $description")

        // Wire immediately to BackgroundTaskScheduler for exact execution
        BackgroundTaskScheduler.scheduleReminderAlarm(
            context = context,
            reminderId = entity.id,
            description = entity.description,
            scheduledEpochMs = entity.scheduledEpochMs,
            requestingContact = entity.requestingContact
        )

        val sdf = SimpleDateFormat("hh:mm a", Locale.getDefault()).apply { this.timeZone = timeZone }
        val timeStr = sdf.format(Date(targetEpoch))
        val dayStr = if (isTomorrow) "naale" else "innu"

        val confirmMsg = "🤖: Sheri machu, $dayStr $timeStr-n '$description' reminder set cheythu 👍"

        ReminderParseResult(
            success = true,
            reminder = entity,
            confirmationMessage = confirmMsg
        )
    }

    suspend fun listReminders(contactName: String): String = withContext(Dispatchers.IO) {
        val reminders = dao.getActiveRemindersForContact(contactName)
        if (reminders.isEmpty()) {
            return@withContext "🤖: Machu, ninakku ippo active reminders onnum illa."
        }

        val sdf = SimpleDateFormat("MMM dd, hh:mm a", Locale.getDefault()).apply { this.timeZone = timeZone }
        val sb = StringBuilder("🤖: Machu, ninakku ulla reminders:\n")
        reminders.forEachIndexed { index, r ->
            val dateStr = sdf.format(Date(r.scheduledEpochMs))
            sb.append("${index + 1}. $dateStr - ${r.description}\n")
        }
        sb.toString().trim()
    }

    suspend fun cancelLatestReminder(contactName: String): String = withContext(Dispatchers.IO) {
        val reminders = dao.getActiveRemindersForContact(contactName)
        if (reminders.isEmpty()) {
            return@withContext "🤖: Cancel cheyyan active reminders onnum illa machu."
        }
        val target = reminders.last()
        dao.updateReminder(target.copy(status = "cancelled"))
        BackgroundTaskScheduler.cancelReminderAlarm(context, target.id)
        Log.i(TAG, "Cancelled reminder ${target.id} for $contactName")
        "🤖: Sheri machu, '${target.description}' reminder cancel cheythu 👍"
    }

    suspend fun rescheduleAllActiveReminders() = withContext(Dispatchers.IO) {
        val active = dao.getAllActiveReminders()
        val now = System.currentTimeMillis()
        var scheduledCount = 0
        for (reminder in active) {
            if (reminder.scheduledEpochMs > now) {
                BackgroundTaskScheduler.scheduleReminderAlarm(
                    context = context,
                    reminderId = reminder.id,
                    description = reminder.description,
                    scheduledEpochMs = reminder.scheduledEpochMs,
                    requestingContact = reminder.requestingContact
                )
                scheduledCount++
            }
        }
        Log.i(TAG, "Rescheduled $scheduledCount active reminders after reboot/update.")
    }
}
