package com.thakku.assistant.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.thakku.assistant.background.ThakkuBootReceiver
import com.thakku.assistant.background.ThakkuTaskAlarmReceiver
import com.thakku.assistant.data.local.ScheduleEntity
import com.thakku.assistant.data.local.ThakkuDatabase
import kotlinx.coroutines.flow.Flow
import java.util.Calendar
import java.util.UUID

object ScheduleManager {
    private const val TAG = "ScheduleManager"

    const val STATUS_DRAFT = "DRAFT"
    const val STATUS_REVIEW_PENDING = "REVIEW_PENDING"
    const val STATUS_HANDOFF_PENDING = "HANDOFF_PENDING"
    const val STATUS_HANDED_OFF = "HANDED_OFF"
    const val STATUS_USER_CONFIRMED = "USER_CONFIRMED"
    const val STATUS_FALLBACK_REQUIRED = "FALLBACK_REQUIRED"
    const val STATUS_CANCELLED = "CANCELLED"
    const val STATUS_FAILED = "FAILED"
    const val STATUS_COMPLETED = "COMPLETED"

    const val DEST_CLOCK_APP = "CLOCK_APP"
    const val DEST_CHRONOS_ALARM = "CHRONOS_ALARM"
    const val DEST_CALENDAR_EVENT = "CALENDAR_EVENT"
    const val DEST_TIMER = "TIMER"

    fun observeSchedules(context: Context): Flow<List<ScheduleEntity>> {
        return ThakkuDatabase.getDatabase(context).thakkuDao().observeAllSchedules()
    }

    suspend fun getSchedule(context: Context, id: String): ScheduleEntity? {
        return ThakkuDatabase.getDatabase(context).thakkuDao().getScheduleById(id)
    }

    /**
     * Validates schedule parameters. Returns null if valid, or an error string if invalid.
     */
    fun validateSchedule(
        title: String,
        hour: Int,
        minute: Int,
        targetDateEpochMs: Long?,
        isRecurring: Boolean
    ): String? {
        if (title.isBlank()) return "Schedule title cannot be empty"
        if (hour !in 0..23) return "Hour must be between 0 and 23"
        if (minute !in 0..59) return "Minute must be between 0 and 59"

        if (!isRecurring && targetDateEpochMs != null) {
            val now = System.currentTimeMillis()
            if (targetDateEpochMs < now - 60000) {
                return "Target date cannot be in the past"
            }
        }
        return null
    }

    /**
     * Determines whether the requested schedule is for a future calendar date (not simply repeating or today/tomorrow).
     * Android AlarmClock.ACTION_SET_ALARM only supports daily recurrence or the next 24-hr occurrence.
     */
    fun isSpecificFutureDate(targetDateEpochMs: Long?, isRecurring: Boolean): Boolean {
        if (isRecurring || targetDateEpochMs == null) return false
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply { timeInMillis = targetDateEpochMs }

        // If target is more than 24 hours into the future or on a distinct calendar day past tomorrow
        val dayDiff = target.get(Calendar.DAY_OF_YEAR) - now.get(Calendar.DAY_OF_YEAR)
        val yearDiff = target.get(Calendar.YEAR) - now.get(Calendar.YEAR)
        return (yearDiff > 0) || (dayDiff > 1)
    }

    /**
     * Creates and stores a new draft/review schedule in Room.
     */
    suspend fun createSchedule(
        context: Context,
        title: String,
        description: String,
        hour: Int,
        minute: Int,
        isRecurring: Boolean,
        repeatDays: String,
        targetDateEpochMs: Long?,
        destinationType: String = DEST_CLOCK_APP
    ): Result<ScheduleEntity> {
        val error = validateSchedule(title, hour, minute, targetDateEpochMs, isRecurring)
        if (error != null) {
            return Result.failure(IllegalArgumentException(error))
        }

        val initialStatus = if (isSpecificFutureDate(targetDateEpochMs, isRecurring)) {
            STATUS_FALLBACK_REQUIRED
        } else {
            STATUS_REVIEW_PENDING
        }

        val schedule = ScheduleEntity(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            description = description.trim(),
            hour = hour,
            minute = minute,
            isRecurring = isRecurring,
            repeatDays = repeatDays,
            targetDateEpochMs = targetDateEpochMs,
            destinationType = destinationType,
            status = initialStatus,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )

        ThakkuDatabase.getDatabase(context).thakkuDao().insertSchedule(schedule)
        return Result.success(schedule)
    }

    /**
     * Executes the handoff to the Android Clock application.
     * Updates status to HANDED_OFF on launch, or FAILED if no Clock app exists.
     */
    suspend fun launchClockHandoff(context: Context, scheduleId: String): Result<Unit> {
        val dao = ThakkuDatabase.getDatabase(context).thakkuDao()
        val schedule = dao.getScheduleById(scheduleId)
            ?: return Result.failure(IllegalStateException("Schedule not found: $scheduleId"))

        val launchResult = ClockHandoffHelper.launchClockHandoff(context, schedule)
        return if (launchResult.isSuccess) {
            dao.updateSchedule(
                schedule.copy(
                    status = STATUS_HANDED_OFF,
                    updatedAt = System.currentTimeMillis()
                )
            )
            Result.success(Unit)
        } else {
            dao.updateSchedule(
                schedule.copy(
                    status = STATUS_FAILED,
                    notes = "Clock intent launch failed: ${launchResult.exceptionOrNull()?.message}",
                    updatedAt = System.currentTimeMillis()
                )
            )
            launchResult
        }
    }

    /**
     * Manual confirmation by user after returning from the Clock app.
     */
    suspend fun confirmUserSavedInClock(context: Context, scheduleId: String) {
        val dao = ThakkuDatabase.getDatabase(context).thakkuDao()
        val schedule = dao.getScheduleById(scheduleId) ?: return
        dao.updateSchedule(
            schedule.copy(
                status = STATUS_USER_CONFIRMED,
                destinationType = DEST_CLOCK_APP,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    /**
     * User reports alarm was NOT saved in Clock (or wants to retry).
     */
    suspend fun setHandoffPendingRetry(context: Context, scheduleId: String) {
        val dao = ThakkuDatabase.getDatabase(context).thakkuDao()
        val schedule = dao.getScheduleById(scheduleId) ?: return
        dao.updateSchedule(
            schedule.copy(
                status = STATUS_HANDOFF_PENDING,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    /**
     * Switch schedule to CHRONOS internal exact alarm.
     */
    suspend fun scheduleAsChronosInternalAlarm(context: Context, scheduleId: String): Result<Unit> {
        val dao = ThakkuDatabase.getDatabase(context).thakkuDao()
        val schedule = dao.getScheduleById(scheduleId)
            ?: return Result.failure(IllegalStateException("Schedule not found"))

        // Calculate trigger epoch
        val triggerEpoch = calculateTriggerMillis(schedule)
        scheduleInternalAlarm(context, schedule.id, schedule.title, triggerEpoch)

        dao.updateSchedule(
            schedule.copy(
                destinationType = DEST_CHRONOS_ALARM,
                status = STATUS_USER_CONFIRMED,
                updatedAt = System.currentTimeMillis()
            )
        )
        return Result.success(Unit)
    }

    /**
     * Switch schedule to Android Calendar Event.
     */
    suspend fun scheduleAsCalendarEvent(context: Context, scheduleId: String): Result<Unit> {
        val dao = ThakkuDatabase.getDatabase(context).thakkuDao()
        val schedule = dao.getScheduleById(scheduleId)
            ?: return Result.failure(IllegalStateException("Schedule not found"))

        val launchResult = ClockHandoffHelper.launchCalendarHandoff(context, schedule)
        dao.updateSchedule(
            schedule.copy(
                destinationType = DEST_CALENDAR_EVENT,
                status = STATUS_USER_CONFIRMED,
                updatedAt = System.currentTimeMillis()
            )
        )
        return launchResult
    }

    /**
     * Cancels a schedule. If scheduled internally, cancels the pending alarm.
     */
    suspend fun cancelSchedule(context: Context, scheduleId: String) {
        val dao = ThakkuDatabase.getDatabase(context).thakkuDao()
        val schedule = dao.getScheduleById(scheduleId) ?: return

        if (schedule.destinationType == DEST_CHRONOS_ALARM) {
            cancelInternalAlarm(context, scheduleId)
        }

        dao.updateSchedule(
            schedule.copy(
                status = STATUS_CANCELLED,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteSchedule(context: Context, scheduleId: String) {
        val dao = ThakkuDatabase.getDatabase(context).thakkuDao()
        cancelInternalAlarm(context, scheduleId)
        dao.deleteSchedule(scheduleId)
    }

    private fun calculateTriggerMillis(schedule: ScheduleEntity): Long {
        if (schedule.targetDateEpochMs != null && schedule.targetDateEpochMs > System.currentTimeMillis()) {
            return schedule.targetDateEpochMs
        }

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, schedule.hour)
            set(Calendar.MINUTE, schedule.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        // If time already passed today, advance to tomorrow
        if (cal.timeInMillis <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    private fun scheduleInternalAlarm(context: Context, scheduleId: String, title: String, triggerMillis: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ThakkuTaskAlarmReceiver::class.java).apply {
            action = "com.thakku.assistant.ACTION_TRIGGER_SCHEDULE"
            putExtra("scheduleId", scheduleId)
            putExtra("title", title)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getBroadcast(context, ("sched_$scheduleId").hashCode(), intent, flags)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
            } else {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
            }
            Log.i(TAG, "Scheduled internal Chronos alarm for schedule: $scheduleId at $triggerMillis")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to schedule exact alarm: ${e.message}")
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
        }
    }

    private fun cancelInternalAlarm(context: Context, scheduleId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ThakkuTaskAlarmReceiver::class.java).apply {
            action = "com.thakku.assistant.ACTION_TRIGGER_SCHEDULE"
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_NO_CREATE
        }
        val pendingIntent = PendingIntent.getBroadcast(context, ("sched_$scheduleId").hashCode(), intent, flags)
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }
}
