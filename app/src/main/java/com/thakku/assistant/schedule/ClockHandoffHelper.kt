package com.thakku.assistant.schedule

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.util.Log
import com.thakku.assistant.data.local.ScheduleEntity
import java.util.Calendar

object ClockHandoffHelper {
    private const val TAG = "ClockHandoffHelper"

    /**
     * Creates the Intent for setting an alarm in the Android Clock application.
     */
    fun createSetAlarmIntent(schedule: ScheduleEntity): Intent {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, schedule.hour)
            putExtra(AlarmClock.EXTRA_MINUTES, schedule.minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, schedule.title.ifBlank { "Chronos Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false) // Always show UI so user confirms
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }

        if (schedule.isRecurring && schedule.repeatDays.isNotBlank()) {
            val daysList = parseRepeatDaysToCalendarList(schedule.repeatDays)
            if (daysList.isNotEmpty()) {
                intent.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, daysList)
            }
        }

        return intent
    }

    /**
     * Creates the Intent for setting a countdown timer in the Android Clock application.
     */
    fun createSetTimerIntent(label: String, lengthSeconds: Int): Intent {
        return Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, lengthSeconds.coerceAtLeast(1))
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Chronos Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    /**
     * Creates an Intent to open the Android Clock application to show existing alarms.
     */
    fun createShowAlarmsIntent(): Intent {
        return Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    /**
     * Creates an Intent to insert an event into the user's Android Calendar.
     */
    fun createCalendarEventIntent(schedule: ScheduleEntity): Intent {
        val startMillis = schedule.targetDateEpochMs ?: System.currentTimeMillis()
        val endMillis = startMillis + 30 * 60 * 1000 // default 30 min duration

        return Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, schedule.title.ifBlank { "Chronos Scheduled Event" })
            putExtra(CalendarContract.Events.DESCRIPTION, schedule.description)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    /**
     * Launches the Clock alarm intent safely.
     * Returns true if successfully started, false otherwise.
     */
    fun launchClockHandoff(context: Context, schedule: ScheduleEntity): Result<Unit> {
        val intent = createSetAlarmIntent(schedule)
        return try {
            val packageManager = context.packageManager
            if (intent.resolveActivity(packageManager) != null) {
                context.startActivity(intent)
                Result.success(Unit)
            } else {
                // Fallback attempt: try to launch directly or catch ActivityNotFoundException
                try {
                    context.startActivity(intent)
                    Result.success(Unit)
                } catch (e: Exception) {
                    Log.e(TAG, "No Clock application found to handle SET_ALARM", e)
                    Result.failure(e)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch clock handoff", e)
            Result.failure(e)
        }
    }

    /**
     * Launches the Clock timer intent safely.
     */
    fun launchTimerHandoff(context: Context, label: String, seconds: Int): Result<Unit> {
        val intent = createSetTimerIntent(label, seconds)
        return try {
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch timer handoff", e)
            Result.failure(e)
        }
    }

    /**
     * Launches the Clock app to view/delete alarms.
     */
    fun launchShowAlarms(context: Context): Result<Unit> {
        val intent = createShowAlarmsIntent()
        return try {
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch show alarms", e)
            Result.failure(e)
        }
    }

    /**
     * Launches Calendar event insert intent safely.
     */
    fun launchCalendarHandoff(context: Context, schedule: ScheduleEntity): Result<Unit> {
        val intent = createCalendarEventIntent(schedule)
        return try {
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch calendar handoff", e)
            Result.failure(e)
        }
    }

    /**
     * Parses repeat days string (e.g. "2,3,4,5,6") into ArrayList<Int> matching Calendar.SUNDAY..SATURDAY
     */
    fun parseRepeatDaysToCalendarList(repeatDays: String): ArrayList<Int> {
        val list = ArrayList<Int>()
        repeatDays.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in Calendar.SUNDAY..Calendar.SATURDAY }
            .forEach { list.add(it) }
        return list
    }

    /**
     * Formats repeat days into human readable text (e.g. "Weekdays (Mon - Fri)", "Weekends", "Daily")
     */
    fun formatRepeatDays(repeatDays: String): String {
        if (repeatDays.isBlank()) return "One-time"
        val days = repeatDays.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        val allDays = setOf(Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY)
        val weekdays = setOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY)
        val weekends = setOf(Calendar.SATURDAY, Calendar.SUNDAY)

        return when {
            days == allDays -> "Every day"
            days == weekdays -> "Weekdays (Mon – Fri)"
            days == weekends -> "Weekends (Sat – Sun)"
            else -> {
                val names = listOf(
                    Calendar.MONDAY to "Mon",
                    Calendar.TUESDAY to "Tue",
                    Calendar.WEDNESDAY to "Wed",
                    Calendar.THURSDAY to "Thu",
                    Calendar.FRIDAY to "Fri",
                    Calendar.SATURDAY to "Sat",
                    Calendar.SUNDAY to "Sun"
                )
                names.filter { it.first in days }.joinToString(", ") { it.second }
            }
        }
    }

    /**
     * Formats hour and minute into 12-hour or 24-hour readable string.
     */
    fun formatTime(hour: Int, minute: Int): String {
        val amPm = if (hour >= 12) "PM" else "AM"
        val displayHour = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        return String.format("%02d:%02d %s", displayHour, minute, amPm)
    }
}
