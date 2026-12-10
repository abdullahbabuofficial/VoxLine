package com.voxline.app.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class TacticalHaptics(context: Context) {
  private val vibrator: Vibrator? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
      vm?.defaultVibrator
    } else {
      @Suppress("DEPRECATION")
      context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

  @Volatile var enabled: Boolean = true

  fun keyUp() {
    if (!enabled) return
    vibrateSingle(28L, 210)
  }

  fun release() {
    if (!enabled) return
    vibrateSingle(18L, 140)
  }

  fun busyReject() {
    if (!enabled) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val effect = VibrationEffect.createWaveform(longArrayOf(0, 26, 40, 26), intArrayOf(0, 200, 0, 200), -1)
      runCatching { vibrator?.vibrate(effect) }
    } else {
      @Suppress("DEPRECATION")
      runCatching { vibrator?.vibrate(longArrayOf(0, 26, 40, 26), -1) }
    }
  }

  fun incomingRxAlert() {
    if (!enabled) return
    vibrateSingle(14L, 110)
  }

  private fun vibrateSingle(ms: Long, amplitude: Int) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      runCatching { vibrator?.vibrate(VibrationEffect.createOneShot(ms, amplitude)) }
    } else {
      @Suppress("DEPRECATION")
      runCatching { vibrator?.vibrate(ms) }
    }
  }
}
