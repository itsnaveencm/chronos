package com.thakku.assistant

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import com.google.firebase.FirebaseApp
import com.thakku.assistant.workspace.AutoResponderManager
import com.thakku.assistant.workspace.ContactsManager

class ThakkuApp : Application() {

    companion object {
        const val CHANNEL_ACTIVE_ASSISTANT = "chronos_active_channel"
        const val CHANNEL_WAKE_ENGINE = "chronos_wake_engine_channel"

        lateinit var instance: ThakkuApp
            private set
    }

    val contactsManager: ContactsManager by lazy {
        ContactsManager(this)
    }

    val autoResponderManager: AutoResponderManager by lazy {
        AutoResponderManager.getInstance(this)
    }

    override fun onCreate() {
        super.onCreate()
        instance = this

        // Global uncaught exception logger for physical device crash diagnostics
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e("ThakkuApp", "FATAL UNCAUGHT EXCEPTION on thread ${thread.name}: ${throwable.message}", throwable)
            defaultHandler?.uncaughtException(thread, throwable)
        }

        try {
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
            }
            Log.i("ThakkuApp", "Chronos Application initialized with Firebase.")
        } catch (e: Exception) {
            Log.w("ThakkuApp", "Firebase initialization check in ThakkuApp: ${e.message}")
        }

        createNotificationChannels()
        com.thakku.assistant.background.KillSwitchManager.init(this)
        com.thakku.assistant.background.ChronosBackgroundWorker.schedulePeriodicWatchdog(this)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ACTIVE_ASSISTANT,
                "Chronos Active Assistant",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when Chronos coordinates schedules, handles reminders, or auto-replies"
                enableLights(true)
                enableVibration(true)
            }
            manager?.createNotificationChannel(channel)

            val wakeChannel = NotificationChannel(
                CHANNEL_WAKE_ENGINE,
                "Chronos Wake Engine",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent indicator shown only when user-enabled microphone wake listening is active"
                setShowBadge(false)
            }
            manager?.createNotificationChannel(wakeChannel)
        }
    }
}
