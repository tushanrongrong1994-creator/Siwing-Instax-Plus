package com.siwing.instax.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.siwing.instax.R
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Plays synthesized mechanical leaf-shutter & motorized film ejection sound effects using
 * pre-decoded PCM buffers via AudioTrack (USAGE_MEDIA) so audio remains audible on Android 8
 * through Android 16+ regardless of STREAM_SYSTEM / touch-sound / vibrate-mode restrictions.
 * Synchronizes Android 8+ mechanical vibration waveforms with shutter snap & film ejection.
 */
class InstaxFeedbackController(context: Context) {

    private val appContext = context.applicationContext
    private val audioExecutor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()

    private val shutterPcm: WavPcmData? by lazy { loadRawWav(R.raw.shutter_click) }
    private val motorPcm: WavPcmData? by lazy { loadRawWav(R.raw.motor_eject) }

    private val mediaAudioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Vibrator::class.java)
        }
    }

    private var lastShakeTickTimeMs = 0L

    init {
        // Warm up WAV PCM buffers in background so first shutter press has zero I/O delay
        audioExecutor.execute {
            shutterPcm
            motorPcm
        }
    }

    fun playShutterFeedback() {
        playPcmBuffer(shutterPcm, gain = 0.95f)
        triggerShutterSnapHaptic()
    }

    fun playMotorEjectFeedback() {
        playPcmBuffer(motorPcm, gain = 0.90f)
        triggerMotorEjectHaptics()
    }

    internal fun playPcmBlockingForTest(isMotor: Boolean): Boolean {
        val wav = if (isMotor) motorPcm else shutterPcm
        if (wav == null) return false
        val channelMask = if (wav.channelCount >= 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        val encoding = if (wav.bitsPerSample == 8) AudioFormat.ENCODING_PCM_8BIT else AudioFormat.ENCODING_PCM_16BIT
        val format = AudioFormat.Builder()
            .setSampleRate(wav.sampleRate)
            .setChannelMask(channelMask)
            .setEncoding(encoding)
            .build()
        val bufferSize = max(
            wav.pcmBytes.size,
            AudioTrack.getMinBufferSize(wav.sampleRate, channelMask, encoding).coerceAtLeast(wav.pcmBytes.size)
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(mediaAudioAttributes)
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        if (track.state == AudioTrack.STATE_UNINITIALIZED) {
            track.release()
            return false
        }
        val written = track.write(wav.pcmBytes, 0, wav.pcmBytes.size)
        val ready = written > 0 && track.state == AudioTrack.STATE_INITIALIZED
        if (ready) {
            track.play()
            Thread.sleep(80)
            track.stop()
        }
        track.release()
        return ready
    }

    fun triggerShakeBoostTick() {
        val now = System.currentTimeMillis()
        if (now - lastShakeTickTimeMs < 420L) return
        lastShakeTickTimeMs = now

        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            val amplitude = if (v.hasAmplitudeControl()) 48 else VibrationEffect.DEFAULT_AMPLITUDE
            vibrateSafely(v, VibrationEffect.createOneShot(12L, amplitude))
        }
    }

    private fun playPcmBuffer(wav: WavPcmData?, gain: Float) {
        if (wav == null || audioExecutor.isShutdown) return
        audioExecutor.execute {
            runCatching {
                val channelMask = if (wav.channelCount >= 2) {
                    AudioFormat.CHANNEL_OUT_STEREO
                } else {
                    AudioFormat.CHANNEL_OUT_MONO
                }
                val encoding = if (wav.bitsPerSample == 8) {
                    AudioFormat.ENCODING_PCM_8BIT
                } else {
                    AudioFormat.ENCODING_PCM_16BIT
                }
                val format = AudioFormat.Builder()
                    .setSampleRate(wav.sampleRate)
                    .setChannelMask(channelMask)
                    .setEncoding(encoding)
                    .build()

                val minBuf = AudioTrack.getMinBufferSize(wav.sampleRate, channelMask, encoding)
                    .coerceAtLeast(wav.pcmBytes.size)
                val bufferSize = max(wav.pcmBytes.size, minBuf)

                val track = AudioTrack.Builder()
                    .setAudioAttributes(mediaAudioAttributes)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferSize)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                if (track.state == AudioTrack.STATE_UNINITIALIZED) {
                    Log.w(TAG, "AudioTrack uninitialized before static data write")
                    track.release()
                    return@runCatching
                }

                val written = track.write(wav.pcmBytes, 0, wav.pcmBytes.size)
                if (written <= 0 || track.state != AudioTrack.STATE_INITIALIZED) {
                    Log.w(TAG, "AudioTrack write failed (written=$written, state=${track.state})")
                    track.release()
                    return@runCatching
                }
                if (written <= 0) {
                    track.release()
                    return@runCatching
                }

                track.setVolume(gain.coerceIn(0f, 1f))
                track.play()

                val bytesPerSec = wav.sampleRate * wav.channelCount * (wav.bitsPerSample / 8).coerceAtLeast(1)
                val durationMs = ((wav.pcmBytes.size.toLong() * 1000L) / bytesPerSec.coerceAtLeast(1)) + 250L
                audioExecutor.schedule(
                    {
                        runCatching {
                            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                                track.stop()
                            }
                            track.release()
                        }
                    },
                    durationMs,
                    TimeUnit.MILLISECONDS
                )
            }.onFailure { t ->
                Log.w(TAG, "Failed to play PCM effect", t)
            }
        }
    }

    private fun loadRawWav(resId: Int): WavPcmData? {
        return runCatching {
            appContext.resources.openRawResource(resId).use { stream ->
                WavPcmLoader.parse(stream)
            }
        }.onFailure { t ->
            Log.e(TAG, "Failed to load raw WAV resource $resId", t)
        }.getOrNull()
    }

    private fun triggerShutterSnapHaptic() {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            val amplitude = if (v.hasAmplitudeControl()) 220 else VibrationEffect.DEFAULT_AMPLITUDE
            vibrateSafely(v, VibrationEffect.createOneShot(18L, amplitude))
        }
    }

    private fun triggerMotorEjectHaptics() {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            val timings = longArrayOf(
                0L,
                38L, 24L, 38L, 24L, 42L, 24L, 42L, 24L,
                38L, 26L, 34L, 28L, 30L, 30L, 24L
            )
            val amplitudes = intArrayOf(
                0,
                135, 35, 150, 40, 160, 40, 155, 40,
                140, 35, 120, 30, 100, 25, 75
            )
            val effect = if (v.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(timings, amplitudes, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            vibrateSafely(v, effect)
        }
    }

    private fun vibrateSafely(v: Vibrator, effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_TOUCH)
                .build()
            v.vibrate(effect, attrs)
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect)
        }
    }

    fun release() {
        runCatching { audioExecutor.shutdownNow() }
    }

    private companion object {
        const val TAG = "InstaxFeedback"
    }
}
