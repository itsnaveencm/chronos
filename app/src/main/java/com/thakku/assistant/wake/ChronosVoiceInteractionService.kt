package com.thakku.assistant.wake

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.util.Log
import com.thakku.assistant.MainActivity
import com.thakku.assistant.background.BackgroundDiagnosticTracker

private const val TAG = "ChronosVoiceInteract"

/**
 * Legitimate Android VoiceInteractionService integration when user sets CHRONOS
 * as Default Digital Assistant. Does not attempt privileged AlwaysOnHotwordDetector
 * calls that require signature/privileged permissions.
 */
class ChronosVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        Log.i(TAG, "ChronosVoiceInteractionService ready.")
        WakeCapabilityInspector.inspect(applicationContext)
        try {
            BackgroundDiagnosticTracker.getInstance(applicationContext).recordPipelineEvent(
                tag = "WAKE_ENGINE",
                summary = "VoiceInteractionService active as Android Digital Assistant"
            )
        } catch (_: Throwable) {}
    }

    override fun onShutdown() {
        super.onShutdown()
        Log.i(TAG, "ChronosVoiceInteractionService shutdown.")
        WakeCapabilityInspector.inspect(applicationContext)
    }
}

class ChronosVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return ChronosVoiceInteractionSession(this)
    }
}

private class ChronosVoiceInteractionSession(
    private val serviceContext: Context
) : VoiceInteractionSession(serviceContext) {

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        Log.i(TAG, "System Assistant interaction triggered.")
        try {
            BackgroundDiagnosticTracker.getInstance(serviceContext).updateWakeEngineStatus(
                activatedNow = true
            )
            val intent = Intent(serviceContext, MainActivity::class.java).apply {
                action = ChronosWakeForegroundService.ACTION_CHRONOS_WAKE_ACTIVATED
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(ChronosWakeForegroundService.EXTRA_WAKE_TRIGGERED, true)
            }
            serviceContext.startActivity(intent)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to launch CHRONOS from Assistant session: ${e.message}")
        } finally {
            finish()
        }
    }
}
