package com.example.ai.fusion

import com.example.ai.depth.DepthEstimationEngine
import com.example.ai.detection.ClassCatalog
import com.example.ai.tracking.ObjectTracker
import com.example.domain.model.DangerLevel
import com.example.domain.model.DepthMapFrame
import com.example.domain.model.DepthMeasurement
import com.example.domain.model.DepthSource
import com.example.domain.model.DetectedObject
import com.example.domain.model.FineDirectionZone
import com.example.domain.model.FusedObstacle
import com.example.domain.model.HorizontalDirection
import com.example.domain.model.MotionTrend
import com.example.domain.model.NormalizedBox
import com.example.domain.model.SafetySettings

/**
 * Associates detected objects with metric depth measurements, transforms front-camera coordinates,
 * classifies horizontal & fine directional zones, and delegates temporal smoothing to [ObjectTracker].
 */
class SensorFusionEngine(
    private val depthEngine: DepthEstimationEngine,
    private val objectTracker: ObjectTracker
) {

    fun fuseFrame(
        detections: List<DetectedObject>,
        depthFrame: DepthMapFrame?,
        isFrontCamera: Boolean,
        timestampMs: Long,
        settings: SafetySettings
    ): List<FusedObstacle> {
        val filteredDetections = detections.filter { det ->
            det.confidence >= settings.minConfidenceThreshold &&
                (settings.enabledCategories.isEmpty() ||
                    ClassCatalog.normalizeLabel(det.label) in settings.enabledCategories)
        }

        val candidates = filteredDetections.map { det ->
            val displayBox = if (isFrontCamera) {
                det.boundingBox.mirroredHorizontally()
            } else {
                det.boundingBox
            }
            val depthMeasurement = measureDepth(det.boundingBox, depthFrame)
            val direction = classifyHorizontalDirection(displayBox.centerX)
            val fineZone = classifyFineZone(displayBox.centerX)
            CandidateMeasurement(
                rawId = det.rawId,
                label = det.label,
                confidence = det.confidence,
                displayBox = displayBox,
                depth = depthMeasurement,
                direction = direction,
                fineZone = fineZone,
                timestampMs = timestampMs
            )
        }

        return objectTracker.updateTracks(candidates, timestampMs)
    }

    private fun measureDepth(box: NormalizedBox, depthFrame: DepthMapFrame?): DepthMeasurement {
        return depthEngine.measureDepthForBox(box, depthFrame)
    }

    data class CandidateMeasurement(
        val rawId: Int?,
        val label: String,
        val confidence: Float,
        val displayBox: NormalizedBox,
        val depth: DepthMeasurement,
        val direction: HorizontalDirection,
        val fineZone: FineDirectionZone,
        val timestampMs: Long
    )

    companion object {
        fun classifyHorizontalDirection(centerX: Float): HorizontalDirection {
            return when {
                centerX < 1f / 3f -> HorizontalDirection.LEFT
                centerX > 2f / 3f -> HorizontalDirection.RIGHT
                else -> HorizontalDirection.CENTER
            }
        }

        fun classifyFineZone(centerX: Float): FineDirectionZone {
            return when {
                centerX < 0.20f -> FineDirectionZone.FAR_LEFT
                centerX < 0.40f -> FineDirectionZone.SLIGHTLY_LEFT
                centerX <= 0.60f -> FineDirectionZone.DIRECTLY_AHEAD
                centerX <= 0.80f -> FineDirectionZone.SLIGHTLY_RIGHT
                else -> FineDirectionZone.FAR_RIGHT
            }
        }
    }
}
