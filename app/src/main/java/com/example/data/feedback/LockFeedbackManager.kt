package com.example.data.feedback

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class LockFeedbackManager(context: Context) {
  private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
    manager?.defaultVibrator
  } else {
    @Suppress("DEPRECATION")
    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
  }

  private var lastTickMs = 0L

  fun pulseLockAcquired(haptics: Boolean, audio: Boolean) {
    if (haptics) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
      } else {
        @Suppress("DEPRECATION")
        vibrator?.vibrate(45L)
      }
    }
    if (audio) {
      playShortTone(ToneGenerator.TONE_PROP_ACK, 90)
    }
  }

  fun pulseSectorTick(haptics: Boolean) {
    if (!haptics) return
    val now = System.currentTimeMillis()
    if (now - lastTickMs < 110L) return
    lastTickMs = now
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
    } else {
      @Suppress("DEPRECATION")
      vibrator?.vibrate(12L)
    }
  }

  private fun playShortTone(tone: Int, durationMs: Int) {
    try {
      val gen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 35)
      gen.startTone(tone, durationMs)
      android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
        try {
          gen.release()
        } catch (_: Exception) {
        }
      }, durationMs + 60L)
    } catch (_: Exception) {
    }
  }
}
