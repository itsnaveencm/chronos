package com.thakku.assistant.wake

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "ChronosVoiceResponder"
private const val PREFS_NAME = "chronos_wake_prefs"
private const val KEY_VOICE_RESPONSES = "voice_responses_enabled"

/**
 * Lifecycle-safe Android TextToSpeech responder for spoken replies after wake/voice triggers.
 */
class ChronosVoiceResponder private constructor(private val context: Context) : TextToSpeech.OnInitListener {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var tts: TextToSpeech? = null

    @Volatile
    private var isReady = false
    private var pendingUtterance: String? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _voiceResponsesEnabled = MutableStateFlow(prefs.getBoolean(KEY_VOICE_RESPONSES, true))
    val voiceResponsesEnabled: StateFlow<Boolean> = _voiceResponsesEnabled.asStateFlow()

    fun setVoiceResponsesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VOICE_RESPONSES, enabled).apply()
        _voiceResponsesEnabled.value = enabled
        if (!enabled) stopSpeaking()
    }

    fun speak(rawText: String, force: Boolean = false) {
        if (!force && !_voiceResponsesEnabled.value) return
        val cleanText = cleanForSpeech(rawText)
        if (cleanText.isBlank()) return

        if (tts == null) {
            pendingUtterance = cleanText
            try {
                tts = TextToSpeech(context.applicationContext, this)
            } catch (e: Throwable) {
                Log.w(TAG, "TextToSpeech init unavailable: ${e.message}")
            }
            return
        }

        if (!isReady) {
            pendingUtterance = cleanText
            return
        }

        dispatchSpeak(cleanText)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            try {
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                    }
                })
                isReady = true
                pendingUtterance?.let {
                    pendingUtterance = null
                    dispatchSpeak(it)
                }
            } catch (e: Throwable) {
                Log.w(TAG, "TextToSpeech config error: ${e.message}")
            }
        } else {
            Log.w(TAG, "TextToSpeech initialization failed with status=$status")
        }
    }

    private fun dispatchSpeak(text: String) {
        try {
            val id = UUID.randomUUID().toString()
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        } catch (e: Throwable) {
            Log.w(TAG, "TTS speak error: ${e.message}")
            _isSpeaking.value = false
        }
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Throwable) {}
        _isSpeaking.value = false
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Throwable) {}
        tts = null
        isReady = false
        _isSpeaking.value = false
    }

    private fun cleanForSpeech(text: String): String {
        return text
            .replace(Regex("""[*_`#>\[\]]"""), " ")
            .replace(Regex("""[⏰🤖💡🌑📳🧹✅⚠️👤🎙️]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(400)
    }

    companion object {
        @Volatile
        private var instance: ChronosVoiceResponder? = null

        fun getInstance(context: Context): ChronosVoiceResponder {
            return instance ?: synchronized(this) {
                instance ?: ChronosVoiceResponder(context.applicationContext).also { instance = it }
            }
        }
    }
}
