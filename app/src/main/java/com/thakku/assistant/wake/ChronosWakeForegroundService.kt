package com.thakku.assistant.wake

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.thakku.assistant.MainActivity
import com.thakku.assistant.ThakkuApp
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.background.BackgroundEventEngine
import com.thakku.assistant.background.BackgroundEventStatus
import com.thakku.assistant.background.BackgroundSourceIntegration
import com.thakku.assistant.background.KillSwitchManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID
import kotlin.math.sqrt

private const val TAG = "ChronosWakeService"
private const val NOTIFICATION_ID = 8081
private const val SAMPLE_RATE_HZ = 16000
private const val VAD_ENERGY_THRESHOLD = 950.0 // Calibrated PCM16 RMS threshold for speech onset

data class WakeTriggerEvent(
    val timestamp: Long = System.currentTimeMillis(),
    val transcript: String,
    val trailingCommand: String?
)

/**
 * User-enabled foreground microphone wake engine for the wake phrase "CHRONOS".
 * - Started ONLY after explicit user consent & permission grant from visible UI.
 * - Never auto-started from BOOT_COMPLETED (Android 15/16 compliant).
 * - Uses low-power local AudioRecord VAD energy gating before running a short SpeechRecognizer
 *   check, never streaming raw audio to Gemini or external servers.
 */
class ChronosWakeForegroundService : Service() {

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    private var monitorJob: Job? = null
    private var speechRecognizer: SpeechRecognizer? = null

    @Volatile
    private var isVerifyingPhrase = false

    @Volatile
    private var lastTriggerCooldownMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_WAKE_SERVICE || KillSwitchManager.isKillSwitchActive(applicationContext)) {
            stopGracefully("Stopped by user or Kill Switch")
            return START_NOT_STICKY
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            BackgroundDiagnosticTracker.getInstance(applicationContext).updateWakeEngineStatus(
                micPermissionGranted = false,
                foregroundServiceActive = false,
                activeDetectionMode = "INACTIVE",
                error = "RECORD_AUDIO permission missing; cannot start wake microphone service."
            )
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val notification = buildOngoingNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Cannot promote to microphone foreground service: ${e.message}", e)
            BackgroundDiagnosticTracker.getInstance(applicationContext).updateWakeEngineStatus(
                foregroundServiceActive = false,
                activeDetectionMode = "START_FAILED",
                error = "Android prevented microphone FGS start (${e.javaClass.simpleName}): ${e.message}"
            )
            _isRunning.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        _isRunning.value = true
        setUserOptInEnabled(applicationContext, true)
        WakeCapabilityInspector.inspect(applicationContext)
        startLowPowerVadLoop()
        return START_STICKY
    }

    private fun startLowPowerVadLoop() {
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch {
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3200)
            val frameBuffer = ShortArray(1600) // 100ms frames at 16kHz

            var audioRecord: AudioRecord? = null
            var consecutiveSpeechFrames = 0

            while (isActive && _isRunning.value && !KillSwitchManager.isKillSwitchActive(applicationContext)) {
                if (isVerifyingPhrase) {
                    try {
                        audioRecord?.stop()
                        audioRecord?.release()
                    } catch (_: Throwable) {}
                    audioRecord = null
                    delay(200L)
                    continue
                }

                if (audioRecord == null) {
                    try {
                        @Suppress("MissingPermission")
                        val rec = AudioRecord(
                            MediaRecorder.AudioSource.VOICE_RECOGNITION,
                            SAMPLE_RATE_HZ,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            minBuf
                        )
                        if (rec.state != AudioRecord.STATE_INITIALIZED) {
                            rec.release()
                            BackgroundDiagnosticTracker.getInstance(applicationContext).updateWakeEngineStatus(
                                error = "AudioRecord failed to initialize on this device."
                            )
                            delay(2000L)
                            continue
                        }
                        rec.startRecording()
                        audioRecord = rec
                    } catch (e: SecurityException) {
                        Log.e(TAG, "Microphone permission revoked mid-session: ${e.message}")
                        stopGracefully("RECORD_AUDIO permission revoked")
                        break
                    } catch (e: Throwable) {
                        Log.w(TAG, "AudioRecord error: ${e.message}")
                        delay(1500L)
                        continue
                    }
                }

                val read = try {
                    audioRecord.read(frameBuffer, 0, frameBuffer.size)
                } catch (e: Throwable) {
                    -1
                }

                if (read > 0) {
                    val rms = computeRms(frameBuffer, read)
                    if (rms >= VAD_ENERGY_THRESHOLD) {
                        consecutiveSpeechFrames++
                        if (consecutiveSpeechFrames >= 2 &&
                            System.currentTimeMillis() - lastTriggerCooldownMs > 1800L
                        ) {
                            consecutiveSpeechFrames = 0
                            // Release AudioRecord briefly so SpeechRecognizer has exclusive mic access
                            try {
                                audioRecord.stop()
                                audioRecord.release()
                            } catch (_: Throwable) {}
                            audioRecord = null
                            triggerShortPhraseVerification()
                        }
                    } else {
                        consecutiveSpeechFrames = 0
                    }
                } else {
                    delay(120L)
                }
            }

            try {
                audioRecord?.stop()
                audioRecord?.release()
            } catch (_: Throwable) {}
        }
    }

    private fun computeRms(samples: ShortArray, count: Int): Double {
        if (count <= 0) return 0.0
        var sum = 0.0
        for (i in 0 until count) {
            val s = samples[i].toDouble()
            sum += s * s
        }
        return sqrt(sum / count)
    }

    private fun triggerShortPhraseVerification() {
        if (isVerifyingPhrase) return
        if (!SpeechRecognizer.isRecognitionAvailable(applicationContext)) {
            BackgroundDiagnosticTracker.getInstance(applicationContext).updateWakeEngineStatus(
                error = "Android SpeechRecognizer is unavailable on this device."
            )
            return
        }

        isVerifyingPhrase = true
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                val sr = SpeechRecognizer.createSpeechRecognizer(applicationContext)
                speechRecognizer = sr

                val timeoutRunnable = Runnable {
                    if (isVerifyingPhrase) {
                        finishVerificationCycle()
                    }
                }
                mainHandler.postDelayed(timeoutRunnable, 3600L)

                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}

                    override fun onError(error: Int) {
                        mainHandler.removeCallbacks(timeoutRunnable)
                        finishVerificationCycle()
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        if (matches != null && checkForWakePhrase(matches, finalResult = false)) {
                            mainHandler.removeCallbacks(timeoutRunnable)
                            finishVerificationCycle()
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        mainHandler.removeCallbacks(timeoutRunnable)
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        if (matches != null) {
                            checkForWakePhrase(matches, finalResult = true)
                        }
                        finishVerificationCycle()
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }
                sr.startListening(intent)
            } catch (e: Throwable) {
                Log.w(TAG, "Short SpeechRecognizer burst failed: ${e.message}")
                finishVerificationCycle()
            }
        }
    }

    private fun finishVerificationCycle() {
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            } catch (_: Throwable) {}
            speechRecognizer = null
            lastTriggerCooldownMs = System.currentTimeMillis()
            isVerifyingPhrase = false
        }
    }

    private fun checkForWakePhrase(candidates: List<String>, finalResult: Boolean): Boolean {
        for (raw in candidates) {
            val wakeMatch = matchChronosWakePhrase(raw)
            if (wakeMatch.matched) {
                Log.i(TAG, "Wake phrase CHRONOS matched (trailingCommand='${wakeMatch.trailingCommand}')")
                lastTriggerCooldownMs = System.currentTimeMillis()

                BackgroundDiagnosticTracker.getInstance(applicationContext).updateWakeEngineStatus(
                    activatedNow = true
                )
                BackgroundEventEngine.getInstance(applicationContext).recordStage(
                    sourceIntegration = BackgroundSourceIntegration.WAKE_ENGINE,
                    sourceAccount = "ChronosWakeForegroundService",
                    chatOrContactId = "LocalVoiceWake",
                    eventId = UUID.randomUUID().toString(),
                    eventType = "WAKE_PHRASE_CHRONOS",
                    status = BackgroundEventStatus.VALIDATED,
                    permissionScope = "RECORD_AUDIO_USER_ENABLED",
                    stageSummary = if (!wakeMatch.trailingCommand.isNullOrBlank()) {
                        "Wake phrase + command captured"
                    } else {
                        "Wake phrase CHRONOS detected"
                    }
                )

                val event = WakeTriggerEvent(
                    transcript = raw,
                    trailingCommand = wakeMatch.trailingCommand
                )
                scope.launch {
                    _wakeEvents.emit(event)
                }

                // Bring CHRONOS to foreground to handle voice command or acknowledge immediately
                try {
                    val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
                        action = ACTION_CHRONOS_WAKE_ACTIVATED
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        putExtra(EXTRA_WAKE_TRIGGERED, true)
                        if (!wakeMatch.trailingCommand.isNullOrBlank()) {
                            putExtra(EXTRA_WAKE_COMMAND, wakeMatch.trailingCommand)
                        }
                    }
                    startActivity(launchIntent)
                } catch (e: Throwable) {
                    Log.w(TAG, "Unable to launch activity from wake service (background restriction): ${e.message}")
                    if (!wakeMatch.trailingCommand.isNullOrBlank()) {
                        // Speak confirmation or handle gracefully without silent failure
                        ChronosVoiceResponder.getInstance(applicationContext).speak("Chronos heard: ${wakeMatch.trailingCommand}")
                    }
                }
                return true
            }
        }
        return false
    }

    private fun buildOngoingNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            8080,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ChronosWakeForegroundService::class.java).apply {
            action = ACTION_STOP_WAKE_SERVICE
        }
        val stopPending = PendingIntent.getService(
            this,
            8082,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, ThakkuApp.CHANNEL_WAKE_ENGINE)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val stopAction = Notification.Action.Builder(
            android.R.drawable.ic_media_pause,
            "Stop Listening",
            stopPending
        ).build()

        return builder
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("CHRONOS Wake Engine")
            .setContentText("CHRONOS is listening for its wake phrase.")
            .setContentIntent(contentPending)
            .setOngoing(true)
            .addAction(stopAction)
            .build()
    }

    private fun stopGracefully(reason: String) {
        Log.i(TAG, "Stopping ChronosWakeForegroundService: $reason")
        _isRunning.value = false
        setUserOptInEnabled(applicationContext, false)
        monitorJob?.cancel()
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            } catch (_: Throwable) {}
            speechRecognizer = null
        }
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {}
        WakeCapabilityInspector.inspect(applicationContext)
        stopSelf()
    }

    override fun onDestroy() {
        _isRunning.value = false
        monitorJob?.cancel()
        scope.cancel()
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
            } catch (_: Throwable) {}
            speechRecognizer = null
        }
        WakeCapabilityInspector.inspect(applicationContext)
        super.onDestroy()
    }

    data class WakeMatchResult(val matched: Boolean, val trailingCommand: String? = null)

    companion object {
        const val ACTION_STOP_WAKE_SERVICE = "com.thakku.assistant.ACTION_STOP_WAKE_SERVICE"
        const val ACTION_CHRONOS_WAKE_ACTIVATED = "com.thakku.assistant.ACTION_CHRONOS_WAKE_ACTIVATED"
        const val EXTRA_WAKE_TRIGGERED = "extra_wake_triggered"
        const val EXTRA_WAKE_COMMAND = "extra_wake_command"
        private const val PREFS_WAKE = "chronos_wake_prefs"
        private const val KEY_WAKE_USER_ENABLED = "wake_service_user_enabled"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _wakeEvents = MutableSharedFlow<WakeTriggerEvent>(extraBufferCapacity = 8)
        val wakeEvents: SharedFlow<WakeTriggerEvent> = _wakeEvents.asSharedFlow()

        fun isUserOptInEnabled(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_WAKE, Context.MODE_PRIVATE)
                .getBoolean(KEY_WAKE_USER_ENABLED, false)
        }

        fun setUserOptInEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_WAKE, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_WAKE_USER_ENABLED, enabled).apply()
        }

        fun matchChronosWakePhrase(transcript: String): WakeMatchResult {
            val normalized = transcript.trim().lowercase(Locale.ROOT)
            val regex = Regex("""^(?:hey\s+|ok\s+|okay\s+|hi\s+)?(?:chronos|cronos|kronos|chronus)(?:[,:\s]+(.*))?$""")
            val match = regex.find(normalized)
            return if (match != null) {
                val cmd = match.groupValues.getOrNull(1)?.trim()?.ifBlank { null }
                WakeMatchResult(matched = true, trailingCommand = cmd)
            } else {
                // Also match phrase if spoken mid-sentence with "hey chronos"
                val mid = Regex("""\b(?:hey\s+)?(?:chronos|cronos|kronos)\b[,:\s]*(.*)$""").find(normalized)
                if (mid != null) {
                    WakeMatchResult(matched = true, trailingCommand = mid.groupValues[1].trim().ifBlank { null })
                } else {
                    WakeMatchResult(matched = false)
                }
            }
        }

        fun start(context: Context): Result<Boolean> {
            if (KillSwitchManager.isKillSwitchActive(context)) {
                return Result.failure(IllegalStateException("Master Kill Switch is active."))
            }
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                return Result.failure(SecurityException("Microphone permission (RECORD_AUDIO) is required."))
            }
            return try {
                val intent = Intent(context, ChronosWakeForegroundService::class.java)
                ContextCompat.startForegroundService(context, intent)
                Result.success(true)
            } catch (e: Throwable) {
                BackgroundDiagnosticTracker.getInstance(context).updateWakeEngineStatus(
                    error = "Failed to start Wake Foreground Service: ${e.message}"
                )
                Result.failure(e)
            }
        }

        fun stop(context: Context) {
            _isRunning.value = false
            setUserOptInEnabled(context, false)
            try {
                context.stopService(Intent(context, ChronosWakeForegroundService::class.java))
            } catch (_: Throwable) {}
            WakeCapabilityInspector.inspect(context)
        }
    }
}
