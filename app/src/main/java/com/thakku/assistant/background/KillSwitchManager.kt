package com.thakku.assistant.background

import android.app.NotificationManager
import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object KillSwitchManager {
    private const val TAG = "KillSwitchManager"
    private const val PREFS_NAME = "thakku_kill_switch_prefs"
    private const val KEY_KILL_SWITCH = "pref_kill_switch_active"

    private val _isKillSwitchActive = MutableStateFlow(false)
    val isKillSwitchActive: StateFlow<Boolean> = _isKillSwitchActive.asStateFlow()

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _isKillSwitchActive.value = prefs.getBoolean(KEY_KILL_SWITCH, false)
    }

    fun isKillSwitchActive(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_KILL_SWITCH, false)
    }

    fun setKillSwitch(context: Context, active: Boolean) {
        _isKillSwitchActive.value = active
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_KILL_SWITCH, active).apply()

        if (active) {
            Log.w(TAG, "EMERGENCY KILL SWITCH ACTIVATED: Halting all background processing and notifications.")
            try {
                com.thakku.assistant.wake.ChronosWakeForegroundService.stop(context)
            } catch (_: Throwable) {}
            try {
                com.thakku.assistant.telegram.bot.TelegramBotManager.getInstance(context).pause()
            } catch (_: Throwable) {}
            try {
                ChronosBackgroundWorker.cancelAll(context)
            } catch (_: Throwable) {}
            try {
                val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                notifManager?.cancelAll()
            } catch (e: Exception) {
                Log.e(TAG, "Error cancelling notifications on shutdown: ${e.message}")
            }
        } else {
            Log.i(TAG, "Kill switch deactivated. Normal operation and background scheduling resumed.")
            try {
                com.thakku.assistant.workspace.WhatsAppNotificationListenerService.requestListenerRebind(context)
            } catch (e: Exception) {
                Log.e(TAG, "Error requesting rebind on resume: ${e.message}")
            }
            try {
                ChronosBackgroundWorker.schedulePeriodicWatchdog(context)
            } catch (_: Throwable) {}
        }
    }
}
