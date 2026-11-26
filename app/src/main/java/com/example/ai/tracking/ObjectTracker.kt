package com.example.ai.tracking

import com.example.ai.fusion.SensorFusionEngine.CandidateMeasurement
import com.example.domain.model.DangerLevel
import com.example.domain.model.DepthSource
import com.example.domain.model.FusedObstacle
import com.example.domain.model.MotionTrend
import com.example.domain.model.NormalizedBox
import kotlin.math.abs

/**
 * IoU-based multi-frame object tracker with EMA distance smoothing, impossible-jump rejection,
 * stale-track expiration, and evidence-gated motion/approach trend detection.
 */
class ObjectTracker(
    private val iouMatchThreshold: Float = 0.25f,
    private val staleTimeoutMs: Long = 900L,
    private val emaAlpha: Float = 0.35f,
    private val maxPlausibleSingleFrameJumpMeters: Float = 2.8f
) {

    private data class TrackState(
        val trackId: Int,
        var rawDetectorId: Int?,
        var label: String,
        var confidence: Float,
        var box: NormalizedBox,
        var smoothedDistanceMeters: Float?,
        var previousSmoothedDistanceMeters: Float?,
        var depthConfidence: Float,
        var depthSource: DepthSource,
        var consecutiveFrames: Int,
        var approachingStreak: Int,
        var recedingStreak: Int,
        var lastSeenMs: Long
    )

    private val activeTracks = mutableListOf<TrackState>()
    private var nextTrackId = 1

    @Synchronized
    fun updateTracks(
        candidates: List<CandidateMeasurement>,
        timestampMs: Long
    ): List<FusedObstacle> {
        // Expire stale tracks first so outdated measurements never linger
        activeTracks.removeAll { timestampMs - it.lastSeenMs > staleTimeoutMs }

        val unmatchedTracks = activeTracks.toMutableList()
        val updatedObstacles = mutableListOf<FusedObstacle>()

        for (candidate in candidates) {
            val matched = findBestTrackMatch(candidate, unmatchedTracks)
            if (matched != null) {
                unmatchedTracks.remove(matched)
                val updated = updateExistingTrack(matched, candidate, timestampMs)
                updatedObstacles.add(updated)
            } else {
                val created = createNewTrack(candidate, timestampMs)
                activeTracks.add(created)
                updatedObstacles.add(toFusedObstacle(created, candidate))
            }
        }

        return updatedObstacles
    }

    @Synchronized
    fun reset() {
        activeTracks.clear()
        nextTrackId = 1
    }

    private fun findBestTrackMatch(
        candidate: CandidateMeasurement,
        pool: List<TrackState>
    ): TrackState? {
        // Prefer matching by detector tracking ID + same label first
        if (candidate.rawId != null) {
            val idMatch = pool.firstOrNull {
                it.rawDetectorId == candidate.rawId && it.label.equals(candidate.label, ignoreCase = true)
            }
            if (idMatch != null) return idMatch
        }

        var bestTrack: TrackState? = null
        var bestIou = iouMatchThreshold
        for (track in pool) {
            if (!track.label.equals(candidate.label, ignoreCase = true)) continue
            val iou = track.box.iou(candidate.displayBox)
            if (iou >= bestIou) {
                bestIou = iou
                bestTrack = track
            }
        }
        return bestTrack
    }

    private fun updateExistingTrack(
        track: TrackState,
        candidate: CandidateMeasurement,
        timestampMs: Long
    ): FusedObstacle {
        track.rawDetectorId = candidate.rawId ?: track.rawDetectorId
        track.label = candidate.label
        track.confidence = (track.confidence * 0.4f + candidate.confidence * 0.6f).coerceIn(0f, 1f)
        track.box = candidate.displayBox
        track.consecutiveFrames += 1
        track.lastSeenMs = timestampMs

        val newDepth = candidate.depth
        if (newDepth.depthAvailable && newDepth.distanceMeters != null) {
            val prev = track.smoothedDistanceMeters
            val measured = newDepth.distanceMeters
            if (prev == null) {
                track.smoothedDistanceMeters = measured
                track.previousSmoothedDistanceMeters = measured
                track.depthConfidence = newDepth.confidence
                track.depthSource = newDepth.source
            } else {
                val jump = abs(measured - prev)
                if (jump <= maxPlausibleSingleFrameJumpMeters) {
                    val smoothed = prev * (1f - emaAlpha) + measured * emaAlpha
                    track.previousSmoothedDistanceMeters = prev
                    track.smoothedDistanceMeters = smoothed
                    track.depthConfidence = (track.depthConfidence * 0.4f + newDepth.confidence * 0.6f).coerceIn(0f, 1f)
                    track.depthSource = newDepth.source

                    val delta = smoothed - prev
                    when {
                        delta <= -0.04f -> {
                            track.approachingStreak++
                            track.recedingStreak = 0
                        }
                        delta >= 0.04f -> {
                            track.recedingStreak++
                            track.approachingStreak = 0
                        }
                        else -> {
                            track.approachingStreak = maxOf(0, track.approachingStreak - 1)
                            track.recedingStreak = maxOf(0, track.recedingStreak - 1)
                        }
                    }
                }
            }
        } else {
            // Decay confidence if depth dropped out on this frame
            track.depthConfidence = (track.depthConfidence * 0.7f)
            if (track.depthConfidence < 0.25f) {
                track.smoothedDistanceMeters = null
                track.depthSource = DepthSource.UNAVAILABLE
                track.approachingStreak = 0
                track.recedingStreak = 0
            }
        }

        return toFusedObstacle(track, candidate)
    }

    private fun createNewTrack(
        candidate: CandidateMeasurement,
        timestampMs: Long
    ): TrackState {
        return TrackState(
            trackId = nextTrackId++,
            rawDetectorId = candidate.rawId,
            label = candidate.label,
            confidence = candidate.confidence,
            box = candidate.displayBox,
            smoothedDistanceMeters = candidate.depth.distanceMeters,
            previousSmoothedDistanceMeters = candidate.depth.distanceMeters,
            depthConfidence = candidate.depth.confidence,
            depthSource = candidate.depth.source,
            consecutiveFrames = 1,
            approachingStreak = 0,
            recedingStreak = 0,
            lastSeenMs = timestampMs
        )
    }

    private fun toFusedObstacle(track: TrackState, candidate: CandidateMeasurement): FusedObstacle {
        val trend = when {
            track.consecutiveFrames < 3 || track.smoothedDistanceMeters == null -> MotionTrend.UNKNOWN
            track.approachingStreak >= 3 -> MotionTrend.APPROACHING
            track.recedingStreak >= 3 -> MotionTrend.RECEDING
            else -> MotionTrend.STATIONARY
        }

        return FusedObstacle(
            trackId = track.trackId,
            label = track.label,
            confidence = track.confidence,
            boundingBox = track.box,
            distanceMeters = track.smoothedDistanceMeters,
            depthConfidence = track.depthConfidence,
            depthSource = track.depthSource,
            direction = candidate.direction,
            fineZone = candidate.fineZone,
            motionTrend = trend,
            dangerLevel = DangerLevel.LOW, // Classified downstream by HazardPrioritizationEngine
            hazardScore = 0f,
            consecutiveFrames = track.consecutiveFrames,
            timestampMs = track.lastSeenMs
        )
    }
}
