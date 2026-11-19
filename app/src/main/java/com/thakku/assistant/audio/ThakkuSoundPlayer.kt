package com.thakku.assistant.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.sin

class ThakkuSoundPlayer(private val context: Context) {
    private val scope = CoroutineScope(Dispatchers.Default)

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _volume = MutableStateFlow(0.85f)
    val volume: StateFlow<Float> = _volume.asStateFlow()

    fun toggleMute() {
        _isMuted.value = !_isMuted.value
    }

    fun setVolume(vol: Float) {
        _volume.value = vol.coerceIn(0f, 1f)
    }

    private fun playTone(frequencies: List<Float>, durationMs: Int = 120) {
        if (_isMuted.value || _volume.value <= 0.01f) return

        scope.launch {
            try {
                val sampleRate = 22050
                val totalSamples = (sampleRate * (durationMs / 1000f)).toInt()
                val audioData = ShortArray(totalSamples)

                for (i in 0 until totalSamples) {
                    val time = i.toDouble() / sampleRate
                    var sampleVal = 0.0
                    for (freq in frequencies) {
                        sampleVal += sin(2.0 * Math.PI * freq * time)
                    }
                    sampleVal /= frequencies.size
                    // Apply smooth envelope to prevent clicking
                    val envelope = if (i < 200) (i / 200.0)
                    else if (i > totalSamples - 300) ((totalSamples - i) / 300.0)
                    else 1.0

                    audioData[i] = (sampleVal * envelope * Short.MAX_VALUE * _volume.value * 0.4).toInt().toShort()
                }

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(audioData.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(audioData, 0, audioData.size)
                track.play()
            } catch (_: Exception) {
                // Fallback gracefully on audio hardware limitations
            }
        }
    }

    // Playful sound effects
    fun playGreeting() {
        playTone(listOf(660f), 80)
        scope.launch {
            kotlinx.coroutines.delay(90)
            playTone(listOf(880f), 120)
        }
        triggerVibration(longArrayOf(0, 40, 60, 40))
    }

    fun playHappiness() {
        playTone(listOf(523f), 70)
        scope.launch {
            kotlinx.coroutines.delay(75)
            playTone(listOf(659f), 70)
            kotlinx.coroutines.delay(75)
            playTone(listOf(784f), 130)
        }
        triggerVibration(longArrayOf(0, 50, 40, 70))
    }

    fun playSuccess() {
        playHappiness()
    }

    fun playBoop() {
        playTone(listOf(740f), 60)
        triggerVibration(longArrayOf(0, 35))
    }

    fun playConfusion() {
        playTone(listOf(340f), 100)
        scope.launch {
            kotlinx.coroutines.delay(90)
            playTone(listOf(440f), 120)
        }
        triggerVibration(longArrayOf(0, 60, 80, 60))
    }

    fun playCelebration() {
        val notes = listOf(523f, 659f, 784f, 1046f)
        scope.launch {
            for (note in notes) {
                playTone(listOf(note), 90)
                kotlinx.coroutines.delay(85)
            }
        }
        triggerVibration(longArrayOf(0, 70, 50, 70, 50, 120))
    }

    fun playSadness() {
        playTone(listOf(440f), 120)
        scope.launch {
            kotlinx.coroutines.delay(120)
            playTone(listOf(330f), 160)
        }
        triggerVibration(longArrayOf(0, 100))
    }

    private fun triggerVibration(pattern: LongArray) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, -1)
            }
        } catch (_: Exception) {
            // Ignore on devices without vibrator motor
        }
    }
}
