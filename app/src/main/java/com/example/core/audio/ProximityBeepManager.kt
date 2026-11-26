package com.example.core.audio

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import com.example.domain.model.DangerLevel
import com.example.domain.model.FusedObstacle

/**
 * Repeating short audible alerts while the nearest detected obstacle remains in view.
 * Cadence follows a real depth measurement when available; otherwise it uses the detected
 * box size and hazard tier as a rough urgency cue. That fallback is not a distance estimate.
 */
class ProximityBeepManager {
    private val handler = Handler(Looper.getMainLooper())
    private val tone = runCatching {
        ToneGenerator(AudioManager.STREAM_ALARM, 75)
    }.getOrNull()

    @Volatile private var currentIntervalMs: Long? = null
    @Volatile private var released = false

    private val beepRunnable = object : Runnable {
        override fun run() {
            if (released || currentIntervalMs == null) return
            runCatching { tone?.startTone(ToneGenerator.TONE_PROP_BEEP, BEEP_DURATION_MS) }
            handler.postDelayed(this, currentIntervalMs ?: return)
        }
    }

    fun update(obstacle: FusedObstacle?) {
        val interval = obstacle?.let(::cadenceFor)
        handler.post {
            if (released || interval == currentIntervalMs) return@post
            currentIntervalMs = interval
            handler.removeCallbacks(beepRunnable)
            if (interval != null) {
                // Immediate first cue, followed by cadence while the hazard persists.
                handler.post(beepRunnable)
            }
        }
    }

    fun stop() = update(null)

    fun shutdown() {
        released = true
        currentIntervalMs = null
        handler.removeCallbacks(beepRunnable)
        runCatching { tone?.release() }
    }

    private fun cadenceFor(obstacle: FusedObstacle): Long {
        val measuredDistance = obstacle.distanceMeters.takeIf { obstacle.isDistanceReliable }
        if (measuredDistance != null) {
            return when {
                measuredDistance <= 0.8f -> 180L
                measuredDistance <= 1.5f -> 320L
                measuredDistance <= 2.5f -> 550L
                else -> 900L
            }
        }

        // Camera-relative box size is only a rough urgency signal. Never describe it as meters.
        return when {
            obstacle.dangerLevel == DangerLevel.CRITICAL -> 180L
            obstacle.dangerLevel == DangerLevel.HIGH -> 320L
            obstacle.dangerLevel == DangerLevel.MODERATE -> 550L
            obstacle.boundingBox.area >= 0.12f -> 700L
            else -> 1000L
        }
    }

    companion object {
        private const val BEEP_DURATION_MS = 75
    }
}
