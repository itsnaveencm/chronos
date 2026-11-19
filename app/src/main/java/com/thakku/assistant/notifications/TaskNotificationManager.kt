package com.thakku.assistant.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.thakku.assistant.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class TaskNotificationManager(private val context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    private val _isPushNotificationsEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_PUSH_ENABLED, true)
    )
    val isPushNotificationsEnabled: StateFlow<Boolean> = _isPushNotificationsEnabled.asStateFlow()

    private val _isApprovalNotificationsEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_APPROVAL_ENABLED, true)
    )
    val isApprovalNotificationsEnabled: StateFlow<Boolean> = _isApprovalNotificationsEnabled.asStateFlow()

    private val _isFailureNotificationsEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_FAILURE_ENABLED, true)
    )
    val isFailureNotificationsEnabled: StateFlow<Boolean> = _isFailureNotificationsEnabled.asStateFlow()

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Task Approvals & Failures",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Urgent alerts when autonomous tasks require clearance or fail execution"
                enableLights(true)
                enableVibration(true)
                setShowBadge(true)
            }
            notificationManager?.createNotificationChannel(channel)
        }
    }

    fun setPushNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PUSH_ENABLED, enabled).apply()
        _isPushNotificationsEnabled.value = enabled
    }

    fun setApprovalNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_APPROVAL_ENABLED, enabled).apply()
        _isApprovalNotificationsEnabled.value = enabled
    }

    fun setFailureNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FAILURE_ENABLED, enabled).apply()
        _isFailureNotificationsEnabled.value = enabled
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            notificationManager?.areNotificationsEnabled() ?: true
        }
    }

    /**
     * Dispatches a high-priority push notification when an autonomous task
     * requires human-in-the-loop security approval.
     */
    fun notifyApprovalRequired(
        taskId: String,
        taskTitle: String,
        actionTitle: String,
        consequence: String
    ): Boolean {
        if (!_isPushNotificationsEnabled.value || !_isApprovalNotificationsEnabled.value) {
            return false
        }
        if (!hasNotificationPermission()) {
            return false
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NAVIGATE_TO, NAV_APPROVALS)
            putExtra(EXTRA_TASK_ID, taskId)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            taskId.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bigText = "Security clearance required for action:\n• Action: $actionTitle\n• Consequence: $consequence\n• Task: $taskTitle\n\nTap to review and approve in Thakku."

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("⚠️ Clearance Required: $actionTitle")
            .setContentText("Task \"$taskTitle\" needs your approval before proceeding.")
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(
                android.R.drawable.ic_menu_agenda,
                "Review in Vault",
                pendingIntent
            )
            .build()

        val notificationId = ("approval_$taskId").hashCode()
        notificationManager?.notify(notificationId, notification)
        return true
    }

    /**
     * Dispatches a high-priority push notification when an autonomous task
     * or background execution has failed.
     */
    fun notifyTaskFailed(
        taskId: String,
        taskTitle: String,
        failureReason: String
    ): Boolean {
        if (!_isPushNotificationsEnabled.value || !_isFailureNotificationsEnabled.value) {
            return false
        }
        if (!hasNotificationPermission()) {
            return false
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NAVIGATE_TO, NAV_TASK_HISTORY)
            putExtra(EXTRA_TASK_ID, taskId)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            taskId.hashCode() + 1000,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bigText = "Task execution failed to complete:\n• Task: $taskTitle\n• Error details: $failureReason\n\nTap to inspect error details and logs in Task History."

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("❌ Task Failed: $taskTitle")
            .setContentText("Error: $failureReason")
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(
                android.R.drawable.ic_menu_info_details,
                "Inspect Log",
                pendingIntent
            )
            .build()

        val notificationId = ("failure_$taskId").hashCode()
        notificationManager?.notify(notificationId, notification)
        return true
    }

    fun sendTestApprovalNotification(): Boolean {
        return notifyApprovalRequired(
            taskId = "test-approval-id",
            taskTitle = "Autonomous 55-Day Semester Study Cycle",
            actionTitle = "Schedule Daily 7:00 AM Revision Alarm",
            consequence = "Will register recurring exact alarm wake-ups on this device."
        )
    }

    fun sendTestFailureNotification(): Boolean {
        return notifyTaskFailed(
            taskId = "test-failure-id",
            taskTitle = "Autonomous Background Gmail Sweep",
            failureReason = "Network connection timeout during token verification while app was closed."
        )
    }

    /**
     * Notifies the user when a Telegram Bot receives a message requiring
     * chat authorization or human-in-the-loop reply approval.
     */
    fun notifyBotApprovalOrDiscovery(
        chatId: String,
        chatTitle: String,
        requiresAuthorization: Boolean,
        previewHint: String
    ): Boolean {
        if (!_isPushNotificationsEnabled.value || !_isApprovalNotificationsEnabled.value) {
            return false
        }
        if (!hasNotificationPermission()) {
            return false
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NAVIGATE_TO, if (requiresAuthorization) "telegram_centre" else NAV_APPROVALS)
            putExtra("CHAT_ID", chatId)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            ("tg_bot_$chatId").hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (requiresAuthorization) {
            "Telegram Bot: New chat \"$chatTitle\""
        } else {
            "Telegram Bot Reply Pending Approval"
        }
        val body = if (requiresAuthorization) {
            "Incoming message received while chat authorization is OFF. Tap to review permissions in CHRONOS."
        } else {
            "A drafted reply for \"$chatTitle\" is waiting in the Approvals Vault."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$body\n($previewHint)"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        notificationManager?.notify(("tg_bot_notif_$chatId").hashCode(), notification)
        return true
    }

    companion object {
        const val CHANNEL_ID = "thakku_task_alerts_channel"
        const val PREFS_NAME = "thakku_notification_settings"
        const val KEY_PUSH_ENABLED = "push_notifications_enabled"
        const val KEY_APPROVAL_ENABLED = "approval_notifications_enabled"
        const val KEY_FAILURE_ENABLED = "failure_notifications_enabled"

        const val EXTRA_NAVIGATE_TO = "EXTRA_NAVIGATE_TO"
        const val EXTRA_TASK_ID = "EXTRA_TASK_ID"

        const val NAV_APPROVALS = "approvals"
        const val NAV_TASK_HISTORY = "task_history"
    }
}
