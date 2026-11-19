package com.thakku.assistant.wake

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class HardwareHotwordStatus(val label: String, val detail: String) {
    AVAILABLE(
        "DSP Hardware Hotword Supported",
        "Device and privileged voice-interaction role allow hardware DSP hotword monitoring."
    ),
    UNAVAILABLE_THIRD_PARTY_RESTRICTION(
        "Unavailable to Non-System Apps (Android Restriction)",
        "Android restricts AlwaysOnHotwordDetector (CAPTURE_AUDIO_HOTWORD / MANAGE_HOTWORD_DETECTION) to pre-installed system/privileged assistant binaries. Use the user-enabled Foreground Microphone Wake Engine instead."
    ),
    DEFAULT_ASSISTANT_REQUIRED(
        "Default Digital Assistant Role Required",
        "CHRONOS is not set as the device's Default Digital Assistant app."
    ),
    NO_MICROPHONE_HARDWARE(
        "No Microphone Hardware",
        "This device does not report android.hardware.microphone."
    )
}

data class WakeCapabilitySnapshot(
    val hasMicrophoneFeature: Boolean = false,
    val micPermissionGranted: Boolean = false,
    val notificationPermissionGranted: Boolean = false,
    val assistantRoleAvailable: Boolean = false,
    val isDefaultAssistantHeld: Boolean = false,
    val speechRecognitionAvailable: Boolean = false,
    val onDeviceSpeechAvailable: Boolean = false,
    val hardwareHotwordStatus: HardwareHotwordStatus = HardwareHotwordStatus.UNAVAILABLE_THIRD_PARTY_RESTRICTION,
    val foregroundServiceActive: Boolean = false,
    val activeModeLabel: String = "INACTIVE"
)

/**
 * Inspects real Android 16 / device capabilities for wake phrase "CHRONOS".
 * Never fabricates hardware AlwaysOnHotwordDetector availability.
 */
object WakeCapabilityInspector {

    private val _snapshot = MutableStateFlow(WakeCapabilitySnapshot())
    val snapshot: StateFlow<WakeCapabilitySnapshot> = _snapshot.asStateFlow()

    fun inspect(context: Context): WakeCapabilitySnapshot {
        val pm = context.packageManager
        val hasMicFeature = pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
        val micGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        var roleAvailable = false
        var roleHeld = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val rm = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
                if (rm != null) {
                    roleAvailable = rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT)
                    roleHeld = rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)
                }
            } catch (_: Throwable) {}
        }

        val srAvailable = try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (_: Throwable) {
            false
        }

        val onDeviceSr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            } catch (_: Throwable) {
                false
            }
        } else {
            false
        }

        val hasCaptureHotwordPerm = ContextCompat.checkSelfPermission(
            context,
            "android.permission.CAPTURE_AUDIO_HOTWORD"
        ) == PackageManager.PERMISSION_GRANTED

        val hwStatus = when {
            !hasMicFeature -> HardwareHotwordStatus.NO_MICROPHONE_HARDWARE
            !hasCaptureHotwordPerm -> HardwareHotwordStatus.UNAVAILABLE_THIRD_PARTY_RESTRICTION
            !roleHeld -> HardwareHotwordStatus.DEFAULT_ASSISTANT_REQUIRED
            else -> HardwareHotwordStatus.AVAILABLE
        }

        val fgsActive = ChronosWakeForegroundService.isRunning.value
        val activeMode = when {
            fgsActive -> "FOREGROUND_MIC_WAKE (AudioRecord VAD + Short Speech Burst)"
            roleHeld -> "ASSISTANT_GESTURE_READY (Manual / System Trigger)"
            else -> "MANUAL_VOICE_ONLY"
        }

        val snap = WakeCapabilitySnapshot(
            hasMicrophoneFeature = hasMicFeature,
            micPermissionGranted = micGranted,
            notificationPermissionGranted = notifGranted,
            assistantRoleAvailable = roleAvailable,
            isDefaultAssistantHeld = roleHeld,
            speechRecognitionAvailable = srAvailable,
            onDeviceSpeechAvailable = onDeviceSr,
            hardwareHotwordStatus = hwStatus,
            foregroundServiceActive = fgsActive,
            activeModeLabel = activeMode
        )
        _snapshot.value = snap

        try {
            BackgroundDiagnosticTracker.getInstance(context).updateWakeEngineStatus(
                hardwareAvailability = hwStatus.label,
                defaultAssistantStatus = when {
                    roleHeld -> "HELD (Default Digital Assistant)"
                    roleAvailable -> "NOT_DEFAULT_ASSISTANT"
                    else -> "ROLE_UNAVAILABLE"
                },
                phraseStatus = "CHRONOS (Configured)",
                activeDetectionMode = activeMode,
                micPermissionGranted = micGranted,
                foregroundServiceActive = fgsActive
            )
        } catch (_: Throwable) {}

        return snap
    }

    fun createRequestAssistantRoleIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val rm = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT) && !rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
                    return rm.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)
                }
            } catch (_: Throwable) {}
        }
        return Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createVoiceInputSettingsIntent(): Intent {
        return Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
