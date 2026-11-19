package com.thakku.assistant.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.thakku.assistant.data.local.ThakkuDatabase
import com.thakku.assistant.workspace.WhatsAppNotificationListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val TAG = "ThakkuBootReceiver"

class ThakkuBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }

        Log.i(TAG, "Device reboot or package update detected ($action). Restoring state...")

        if (KillSwitchManager.isKillSwitchActive(context)) {
            Log.w(TAG, "Kill switch is active; skipping reboot alarm restoration.")
            return
        }

        val pendingResult = try { goAsync() } catch (_: Throwable) { null }
        CoroutineScope(Dispatchers.IO).launch {
            try {
                restoreState(context)
            } catch (e: Exception) {
                Log.e(TAG, "Error restoring state after boot: ${e.message}", e)
            } finally {
                try {
                    pendingResult?.finish()
                } catch (_: Throwable) {
                }
            }
        }
    }

    suspend fun restoreState(context: Context) {
        val db = ThakkuDatabase.getDatabase(context)
        val dao = db.thakkuDao()

        // 1. Reschedule all active reminders
        val activeReminders = dao.getAllActiveReminders()
        val now = System.currentTimeMillis()
        var restoredCount = 0
        var expiredCount = 0

        for (reminder in activeReminders) {
            if (reminder.scheduledEpochMs > now) {
                BackgroundTaskScheduler.scheduleReminderAlarm(
                    context = context,
                    reminderId = reminder.id,
                    description = reminder.description,
                    scheduledEpochMs = reminder.scheduledEpochMs,
                    requestingContact = reminder.requestingContact
                )
                restoredCount++
            } else {
                // Mark reminder that lapsed while phone was powered off
                dao.updateReminder(reminder.copy(status = "completed"))
                expiredCount++
            }
        }
        Log.i(TAG, "Reboot recovery: Restored $restoredCount reminders, updated $expiredCount expired.")

        // 2. Re-bind Notification Listener & schedule WorkManager watchdog
        try {
            WhatsAppNotificationListenerService.requestListenerRebind(context)
            ChronosBackgroundWorker.schedulePeriodicWatchdog(context)
        } catch (_: Exception) {
        }

        // 3. Android 14/15/16 compliance: NEVER auto-start microphone FGS from BOOT_COMPLETED
        try {
            BackgroundDiagnosticTracker.getInstance(context).updateWakeEngineStatus(
                foregroundServiceActive = false,
                activeDetectionMode = "IDLE_MANUAL_RESTART_REQUIRED_AFTER_REBOOT"
            )
        } catch (_: Exception) {
        }
    }
}
