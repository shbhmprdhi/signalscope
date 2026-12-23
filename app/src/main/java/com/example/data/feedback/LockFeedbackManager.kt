package com.example.data.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.core.logging.SinfigLogger
import com.example.core.logging.TraceCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Satellite-finder style audio tick-tick synthesizer + precision haptic pulse engine.
 * Synthesizes ultra-crisp, short decaying PCM click-tone pips via AudioTrack (safe and
 * reliable across Android 16 / PixelOS without spamming ToneGenerator instances).
 */
class LockFeedbackManager(context: Context) {
  private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
    manager?.defaultVibrator
  } else {
    @Suppress("DEPRECATION")
    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
  }

  private val sampleRate = 24000
  private var lastHapticMs = 0L

  /**
   * Plays a single crisp satellite-finder tick whose pitch and volume scale smoothly
   * with [proximity] in [0f..1f] (0 = far/weak, 1 = dead-on peak / strong 5G).
   */
  suspend fun playFinderTick(
    proximity: Float,
    isPeakLock: Boolean,
    playAudio: Boolean,
    playHaptics: Boolean,
  ) {
    val p = proximity.coerceIn(0f, 1f)
    if (playHaptics) {
      triggerHapticTick(p, isPeakLock)
    }
    if (playAudio) {
      val freqHz = if (isPeakLock) 1240.0 else 520.0 + (p * 560.0)
      val durationMs = if (isPeakLock) 58 else 32
      val amplitude = if (isPeakLock) 0.55 else 0.24 + (p * 0.28)
      withContext(Dispatchers.Default) {
        playPcmTick(freqHz = freqHz, durationMs = durationMs, amplitude = amplitude)
      }
    }
  }

  fun pulsePeakUpgraded(haptics: Boolean, audio: Boolean) {
    if (haptics) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
      } else {
        @Suppress("DEPRECATION")
        vibrator?.vibrate(45L)
      }
    }
    if (audio) {
      // Quick distinct rising double-pip signaling a new record signal peak was auto-locked!
      Thread {
        playPcmTick(freqHz = 880.0, durationMs = 34, amplitude = 0.42)
        Thread.sleep(45)
        playPcmTick(freqHz = 1320.0, durationMs = 52, amplitude = 0.50)
      }.start()
    }
  }

  fun pulseSectorTick(haptics: Boolean) {
    if (!haptics) return
    val now = System.currentTimeMillis()
    if (now - lastHapticMs < 110L) return
    lastHapticMs = now
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
    } else {
      @Suppress("DEPRECATION")
      vibrator?.vibrate(10L)
    }
  }

  private fun triggerHapticTick(proximity: Float, isPeakLock: Boolean) {
    val now = System.currentTimeMillis()
    val minGap = if (isPeakLock) 90L else 60L
    if (now - lastHapticMs < minGap) return
    lastHapticMs = now
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val effect = when {
          isPeakLock -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
          proximity >= 0.72f -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
          else -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        }
        vibrator?.vibrate(effect)
      } else {
        @Suppress("DEPRECATION")
        vibrator?.vibrate(if (isPeakLock) 24L else 12L)
      }
    } catch (e: Exception) {
      SinfigLogger.warn(TraceCategory.AUDIO, "Haptic pulse skipped", e.message.orEmpty())
    }
  }

  /**
   * Computes adaptive tick-tick repeat interval (ms) from proximity [0f..1f]:
   * Far/weak -> slow ~920ms ticks; Peak locked -> crisp rapid ~115ms ticks!
   */
  fun intervalForProximity(proximity: Float, isPeakLock: Boolean): Long {
    if (isPeakLock) return 125L
    val p = proximity.coerceIn(0f, 1f)
    return (940L - (p * 740f).toLong()).coerceIn(145L, 940L)
  }

  private fun playPcmTick(freqHz: Double, durationMs: Int, amplitude: Double) {
    val numSamples = ((sampleRate * durationMs) / 1000).coerceAtLeast(64)
    val pcm = ShortArray(numSamples)
    for (i in 0 until numSamples) {
      val t = i.toDouble() / sampleRate
      // Crisp exponential decay envelope gives a true tactile radar "tick" without harsh popping
      val attack = (i / 18.0).coerceAtMost(1.0)
      val decay = exp(-i.toDouble() / (numSamples * 0.34))
      val sample = sin(2.0 * PI * freqHz * t) * attack * decay * amplitude
      pcm[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    var track: AudioTrack? = null
    try {
      val minBuf = AudioTrack.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      )
      val bufBytes = maxOf(minBuf, numSamples * 2)
      track = AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build(),
        )
        .setAudioFormat(
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build(),
        )
        .setBufferSizeInBytes(bufBytes)
        .setTransferMode(AudioTrack.MODE_STATIC)
        .build()

      track.write(pcm, 0, pcm.size)
      track.play()
      Thread.sleep(durationMs.toLong() + 18L)
    } catch (e: Exception) {
      SinfigLogger.warn(TraceCategory.AUDIO, "Tick audio failed", e.message.orEmpty())
    } finally {
      try {
        track?.stop()
        track?.release()
      } catch (_: Exception) {
      }
    }
  }
}
