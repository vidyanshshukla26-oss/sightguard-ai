package com.example.core.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.domain.model.DangerLevel

/**
 * Provides distinct non-visual haptic patterns aligned with obstacle danger severity
 * and accessibility button confirmations.
 */
class HapticFeedbackManager(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private var lastHazardHapticMs = 0L

    fun triggerForDanger(level: DangerLevel, enabled: Boolean) {
        if (!enabled || vibrator == null || !vibrator.hasVibrator()) return
        val now = System.currentTimeMillis()
        val cooldown = when (level) {
            DangerLevel.CRITICAL -> 900L
            DangerLevel.HIGH -> 1800L
            DangerLevel.MODERATE -> 3200L
            DangerLevel.LOW -> return
        }
        if (now - lastHazardHapticMs < cooldown) return
        lastHazardHapticMs = now

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val effect = when (level) {
                DangerLevel.CRITICAL -> VibrationEffect.createWaveform(
                    longArrayOf(0, 90, 60, 90, 60, 120),
                    intArrayOf(0, 255, 0, 255, 0, 255),
                    -1
                )
                DangerLevel.HIGH -> VibrationEffect.createWaveform(
                    longArrayOf(0, 80, 70, 80),
                    intArrayOf(0, 200, 0, 200),
                    -1
                )
                DangerLevel.MODERATE -> VibrationEffect.createOneShot(60, 140)
                DangerLevel.LOW -> return
            }
            vibrator.vibrate(effect)
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(80L)
        }
    }

    fun triggerActionConfirmation(enabled: Boolean) {
        if (!enabled || vibrator == null || !vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(35L, 120))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(35L)
        }
    }
}
