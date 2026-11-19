package com.thakku.assistant.background

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

private const val TAG = "BackgroundTaskScheduler"

data class ScheduledTaskSpec(
    val taskId: String,
    val title: String,
    val taskType: String, // "CHECK_EMAIL", "WHATSAPP_REPLY", "STUDY_REMINDER", "CLEAN_STORAGE"
    val triggerTimeMillis: Long,
    val payloadJson: String = "{}",
    val isExact: Boolean = false // Exact only when strictly required
)

object BackgroundTaskScheduler {
    const val ACTION_EXECUTE_TASK = "com.thakku.assistant.ACTION_EXECUTE_TASK"
    const val ACTION_TRIGGER_REMINDER = "com.thakku.assistant.ACTION_TRIGGER_REMINDER"

    /**
     * Schedules a background task. Uses exact alarm only if specified;
     * otherwise uses battery-optimized windowed / inexact alarm.
     */
    fun scheduleTask(context: Context, spec: ScheduledTaskSpec) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        val intent = Intent(context, ThakkuTaskAlarmReceiver::class.java).apply {
            action = ACTION_EXECUTE_TASK
            putExtra("taskId", spec.taskId)
            putExtra("title", spec.title)
            putExtra("taskType", spec.taskType)
            putExtra("payloadJson", spec.payloadJson)
        }

        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            spec.taskId.hashCode(),
            intent,
            flags
        )

        val triggerTime = spec.triggerTimeMillis

        if (spec.isExact) {
            // Strict exact alarm (used only when time-critical)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    if (alarmManager.canScheduleExactAlarms()) {
                        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                    } else {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                    }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                } else {
                    alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Exact alarm permission restricted, falling back to inexact: ${e.message}")
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
            }
        } else {
            // Deferrable battery-optimized alarm (windowed execution to allow Doze batching)
            try {
                val windowLengthMs = 15 * 60 * 1000L // 15-minute window for Doze batching
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                    alarmManager.setWindow(AlarmManager.RTC, triggerTime, windowLengthMs, pendingIntent)
                } else {
                    alarmManager.set(AlarmManager.RTC, triggerTime, pendingIntent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to schedule windowed alarm, fallback to set: ${e.message}")
                alarmManager.set(AlarmManager.RTC, triggerTime, pendingIntent)
            }
        }
    }

    /**
     * Schedules a user-facing reminder. Reminders are time-critical user alerts,
     * so they are scheduled using exact/RTC_WAKEUP alarms.
     */
    fun scheduleReminderAlarm(
        context: Context,
        reminderId: String,
        description: String,
        scheduledEpochMs: Long,
        requestingContact: String
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        val intent = Intent(context, ThakkuTaskAlarmReceiver::class.java).apply {
            action = ACTION_TRIGGER_REMINDER
            putExtra("reminderId", reminderId)
            putExtra("description", description)
            putExtra("scheduledEpochMs", scheduledEpochMs)
            putExtra("requestingContact", requestingContact)
        }

        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }

        val requestCode = ("reminder_$reminderId").hashCode()
        val pendingIntent = PendingIntent.getBroadcast(context, requestCode, intent, flags)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, scheduledEpochMs, pendingIntent)
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, scheduledEpochMs, pendingIntent)
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, scheduledEpochMs, pendingIntent)
            } else {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, scheduledEpochMs, pendingIntent)
            }
            Log.i(TAG, "Scheduled reminder alarm for '$description' at $scheduledEpochMs (id: $reminderId)")
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm permission denied for reminder, using setAndAllowWhileIdle: ${e.message}")
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, scheduledEpochMs, pendingIntent)
        }
    }

    fun cancelReminderAlarm(context: Context, reminderId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ThakkuTaskAlarmReceiver::class.java).apply {
            action = ACTION_TRIGGER_REMINDER
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_NO_CREATE
        }
        val requestCode = ("reminder_$reminderId").hashCode()
        val pendingIntent = PendingIntent.getBroadcast(context, requestCode, intent, flags)
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            Log.i(TAG, "Cancelled reminder alarm for id: $reminderId")
        }
    }

    fun cancelTask(context: Context, taskId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ThakkuTaskAlarmReceiver::class.java).apply {
            action = ACTION_EXECUTE_TASK
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_NO_CREATE
        }
        val pendingIntent = PendingIntent.getBroadcast(context, taskId.hashCode(), intent, flags)
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            Log.i(TAG, "Cancelled task alarm for id: $taskId")
        }
    }
}
