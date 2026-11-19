package com.thakku.assistant.background

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.thakku.assistant.telegram.bot.TelegramBotManager
import com.thakku.assistant.workspace.WhatsAppNotificationListenerService
import java.util.concurrent.TimeUnit

private const val TAG = "ChronosBgWorker"
private const val UNIQUE_PERIODIC_WORK = "chronos_background_watchdog_v1"
private const val UNIQUE_RECOVERY_WORK = "chronos_network_recovery_sync_v1"

/**
 * Battery-conscious WorkManager watchdog & offline recovery worker.
 * - Does NOT keep persistent wake locks or continuous polling.
 * - Rebinds NotificationListener if disconnected while permission is granted.
 * - Performs bounded one-shot Telegram Bot update catch-up when network is available.
 */
class ChronosBackgroundWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (KillSwitchManager.isKillSwitchActive(applicationContext)) {
            Log.d(TAG, "Master kill switch active; skipping background maintenance.")
            return Result.success()
        }

        val tracker = BackgroundDiagnosticTracker.getInstance(applicationContext)
        val granted = WhatsAppNotificationListenerService.isNotificationAccessGranted(applicationContext)
        val connected = WhatsAppNotificationListenerService.instance != null
        tracker.refreshSystemStatus(isAccessGranted = granted, isConnected = connected)

        // 1. Recover NotificationListenerService binding if OS killed/unbound the service
        if (granted && !connected) {
            Log.i(TAG, "Watchdog detected unbound NotificationListenerService; requesting rebind.")
            WhatsAppNotificationListenerService.requestListenerRebind(applicationContext)
        }

        // 2. Bounded Telegram Bot update catch-up (only if configured and not paused)
        val botManager = TelegramBotManager.getInstance(applicationContext)
        if (botManager.hasConfiguredToken()) {
            val syncRes = botManager.syncPendingUpdatesOnce()
            if (syncRes.isFailure) {
                val msg = syncRes.exceptionOrNull()?.message ?: "Bot catch-up sync error"
                Log.d(TAG, "Bot catch-up deferred: $msg")
            }
        }

        // 3. Reconnect Personal Telegram (TDLib) encrypted session if active
        val personalManager = com.thakku.assistant.telegram.personal.TelegramPersonalManager.getInstance(applicationContext)
        if (personalManager.hasSavedTdLibCredentials()) {
            runCatching { personalManager.reconnectIfSessionExists() }
        }

        tracker.recordLastBackgroundEvent("WorkManager periodic health & catch-up check completed")
        return Result.success()
    }

    companion object {
        fun schedulePeriodicWatchdog(context: Context) {
            try {
                if (KillSwitchManager.isKillSwitchActive(context)) return
                val request = PeriodicWorkRequestBuilder<ChronosBackgroundWorker>(
                    15, TimeUnit.MINUTES
                )
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()

                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC_WORK,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            } catch (e: Throwable) {
                Log.w(TAG, "WorkManager schedulePeriodicWatchdog skipped: ${e.message}")
            }
        }

        fun enqueueConnectivityRecoverySync(context: Context) {
            try {
                if (KillSwitchManager.isKillSwitchActive(context)) return
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = OneTimeWorkRequestBuilder<ChronosBackgroundWorker>()
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                    .build()

                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    UNIQUE_RECOVERY_WORK,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            } catch (e: Throwable) {
                Log.w(TAG, "WorkManager enqueueConnectivityRecoverySync skipped: ${e.message}")
            }
        }

        fun cancelAll(context: Context) {
            try {
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_PERIODIC_WORK)
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_RECOVERY_WORK)
            } catch (_: Throwable) {}
        }
    }
}
