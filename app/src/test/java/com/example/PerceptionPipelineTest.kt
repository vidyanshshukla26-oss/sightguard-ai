package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.depth.ArCoreDepthEngine
import com.example.ai.detection.YoloLiteRtEngine
import com.example.ai.fusion.SensorFusionEngine
import com.example.ai.tracking.ObjectTracker
import com.example.core.audio.SpeechAlertRequest
import com.example.core.audio.SpeechPriority
import com.example.core.audio.SpeechPriorityScheduler
import com.example.domain.model.AudioSettings
import com.example.domain.model.DangerLevel
import com.example.domain.model.DepthMapFrame
import com.example.domain.model.DepthMeasurement
import com.example.domain.model.DepthSource
import com.example.domain.model.DetectedObject
import com.example.domain.model.DetectionSource
import com.example.domain.model.FineDirectionZone
import com.example.domain.model.HorizontalDirection
import com.example.domain.model.MotionTrend
import com.example.domain.model.NormalizedBox
import com.example.domain.model.SafetySettings
import com.example.safety.prioritization.HazardPrioritizationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PerceptionPipelineTest {

    @Test
    fun `normalized box iou mirroring and nms work accurately`() {
        val boxA = NormalizedBox(0.1f, 0.1f, 0.5f, 0.5f)
        val boxB = NormalizedBox(0.1f, 0.1f, 0.5f, 0.5f)
        assertEquals(1.0f, boxA.iou(boxB), 0.001f)

        val mirrored = NormalizedBox(0.1f, 0.2f, 0.3f, 0.8f).mirroredHorizontally()
        assertEquals(0.7f, mirrored.left, 0.001f)
        assertEquals(0.9f, mirrored.right, 0.001f)

        val d1 = DetectedObject(1, "Chair", 0.9f, boxA, DetectionSource.YOLO_LITERT, 100L)
        val d2 = DetectedObject(2, "Chair", 0.6f, NormalizedBox(0.12f, 0.12f, 0.48f, 0.48f), DetectionSource.YOLO_LITERT, 100L)
        val d3 = DetectedObject(3, "Person", 0.85f, NormalizedBox(0.6f, 0.2f, 0.9f, 0.9f), DetectionSource.YOLO_LITERT, 100L)
        val kept = YoloLiteRtEngine.applyNms(listOf(d1, d2, d3), iouThreshold = 0.45f)
        assertEquals(2, kept.size)
        assertEquals("Chair", kept[0].label)
        assertEquals("Person", kept[1].label)
    }

    @Test
    fun `depth engine computes median distance and rejects sparse invalid buffers`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val depthEngine = ArCoreDepthEngine(context)

        // Valid 20x20 depth frame at 1.45 meters
        val validBuffer = FloatArray(400) { 1.45f }
        validBuffer[0] = Float.NaN
        val frame = DepthMapFrame(20, 20, 1000L, DepthSource.ARCORE, validBuffer, FloatArray(400) { 0.9f })
        val measurement = depthEngine.measureDepthForBox(NormalizedBox(0.2f, 0.2f, 0.8f, 0.8f), frame)
        assertTrue(measurement.depthAvailable)
        assertNotNull(measurement.distanceMeters)
        assertEquals(1.45f, measurement.distanceMeters!!, 0.02f)

        depthEngine.updateLatestDepthFrame(frame)
        assertTrue(
            depthEngine.measureDepthForBox(
                NormalizedBox(0.2f, 0.2f, 0.8f, 0.8f),
                null
            ).depthAvailable
        )
        depthEngine.clearLatestDepthFrame()
        assertFalse(
            depthEngine.measureDepthForBox(
                NormalizedBox(0.2f, 0.2f, 0.8f, 0.8f),
                null
            ).depthAvailable
        )

        val unconfidentFrame = frame.copy(confidenceBuffer = FloatArray(400))
        assertFalse(
            depthEngine.measureDepthForBox(
                NormalizedBox(0.2f, 0.2f, 0.8f, 0.8f),
                unconfidentFrame
            ).depthAvailable
        )

        // Mostly invalid NaN buffer must be rejected honestly
        val sparseBuffer = FloatArray(400) { Float.NaN }
        sparseBuffer[190] = 1.2f
        val badFrame = DepthMapFrame(20, 20, 1000L, DepthSource.ARCORE, sparseBuffer)
        val badMeasurement = depthEngine.measureDepthForBox(NormalizedBox(0.1f, 0.1f, 0.9f, 0.9f), badFrame)
        assertFalse(badMeasurement.depthAvailable)
        assertNull(badMeasurement.distanceMeters)

        // Verify DEPTH16 unsigned millimeter decoding
        val bytes = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        val sampleMm = 1500 // 1.5m
        bytes.putShort(sampleMm.toShort())
        bytes.putShort(0.toShort())
        bytes.flip()
        val decoded = ArCoreDepthEngine.decodeDepth16Buffer(bytes, 2, 1, 500L)
        assertEquals(1.5f, decoded.depthMetersBuffer!![0], 0.01f)
        assertTrue(decoded.depthMetersBuffer!![1].isNaN())

        // DEPTH16 rows may include padding; decode samples by their reported row stride.
        val paddedRows = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        paddedRows.putShort(1000)
        paddedRows.putShort(2000)
        paddedRows.putShort(0) // row padding
        paddedRows.putShort(3000)
        paddedRows.putShort(4000)
        paddedRows.putShort(0) // row padding
        paddedRows.flip()
        val confidence = ByteBuffer.wrap(
            byteArrayOf(0xFF.toByte(), 0, 0xFF.toByte(), 0xFF.toByte())
        )
        val paddedDecoded = ArCoreDepthEngine.decodeDepth16Buffer(
            paddedRows,
            width = 2,
            height = 2,
            timestampMs = 501L,
            rowStrideBytes = 6,
            pixelStrideBytes = 2,
            confidenceBytes = confidence,
            confidenceRowStrideBytes = 2
        )
        assertEquals(1.0f, paddedDecoded.depthMetersBuffer!![0], 0.01f)
        assertEquals(2.0f, paddedDecoded.depthMetersBuffer!![1], 0.01f)
        assertEquals(3.0f, paddedDecoded.depthMetersBuffer!![2], 0.01f)
        assertEquals(4.0f, paddedDecoded.depthMetersBuffer!![3], 0.01f)
        assertEquals(0f, paddedDecoded.confidenceBuffer!![1], 0.001f)
    }

    @Test
    fun `object tracker smooths distances detects approaching trend and expires stale tracks`() {
        val tracker = ObjectTracker(staleTimeoutMs = 500L)
        val box = NormalizedBox(0.35f, 0.3f, 0.65f, 0.8f)

        fun cand(dist: Float, t: Long) = listOf(
            SensorFusionEngine.CandidateMeasurement(
                rawId = 7,
                label = "Person",
                confidence = 0.9f,
                displayBox = box,
                depth = DepthMeasurement(true, dist, 0.9f, 0.9f, DepthSource.ARCORE),
                direction = HorizontalDirection.CENTER,
                fineZone = FineDirectionZone.DIRECTLY_AHEAD,
                timestampMs = t
            )
        )

        val f1 = tracker.updateTracks(cand(2.4f, 100L), 100L).first()
        assertEquals(MotionTrend.UNKNOWN, f1.motionTrend)
        val f2 = tracker.updateTracks(cand(2.1f, 200L), 200L).first()
        val f3 = tracker.updateTracks(cand(1.8f, 300L), 300L).first()
        val f4 = tracker.updateTracks(cand(1.5f, 400L), 400L).first()
        assertEquals(f1.trackId, f4.trackId)
        assertEquals(MotionTrend.APPROACHING, f4.motionTrend)

        // Jump > staleTimeoutMs resets expired tracks
        val f5 = tracker.updateTracks(cand(2.0f, 1500L), 1500L).first()
        assertTrue(f5.trackId != f1.trackId)
    }

    @Test
    fun `hazard prioritizer ranks critical obstacle above low risk`() {
        val prioritizer = HazardPrioritizationEngine()
        val settings = SafetySettings()
        val low = com.example.domain.model.FusedObstacle(
            trackId = 1,
            label = "Potted plant",
            confidence = 0.8f,
            boundingBox = NormalizedBox(0.05f, 0.4f, 0.25f, 0.8f),
            distanceMeters = 3.2f,
            depthConfidence = 0.9f,
            depthSource = DepthSource.ARCORE,
            direction = HorizontalDirection.LEFT,
            fineZone = FineDirectionZone.FAR_LEFT,
            motionTrend = MotionTrend.STATIONARY,
            dangerLevel = DangerLevel.LOW,
            hazardScore = 0f,
            consecutiveFrames = 3,
            timestampMs = 100L
        )
        val critical = low.copy(
            trackId = 2,
            label = "Vehicle",
            boundingBox = NormalizedBox(0.35f, 0.3f, 0.65f, 0.85f),
            distanceMeters = 0.7f,
            direction = HorizontalDirection.CENTER,
            fineZone = FineDirectionZone.DIRECTLY_AHEAD,
            motionTrend = MotionTrend.APPROACHING
        )

        val result = prioritizer.evaluate(listOf(low, critical), settings)
        assertEquals(2, result.primaryHazard?.trackId)
        assertEquals(DangerLevel.CRITICAL, result.primaryHazard?.dangerLevel)
    }

    @Test
    fun `speech scheduler enforces critical preemption and duplicate suppression`() {
        val scheduler = SpeechPriorityScheduler()
        val settings = AudioSettings(alertDebounceMs = 2000L, duplicateSuppressionMs = 4000L)

        val modReq = SpeechAlertRequest(
            message = "Chair, 2.0 meters, slightly left.",
            signature = "chair_left_moderate",
            priority = SpeechPriority.MODERATE,
            timestampMs = 1000L
        )
        assertEquals(
            SpeechPriorityScheduler.DispatchAction.INTERRUPT_AND_SPEAK_NOW,
            scheduler.evaluateIncoming(modReq, settings, isSpeakingNow = false, nowMs = 1000L)
        )
        scheduler.markStarted(modReq, 1000L)

        // Duplicate within suppression window is suppressed
        assertEquals(
            SpeechPriorityScheduler.DispatchAction.SUPPRESS,
            scheduler.evaluateIncoming(modReq.copy(timestampMs = 2500L), settings, isSpeakingNow = false, nowMs = 2500L)
        )

        // Critical hazard interrupts active moderate speech immediately
        val critReq = SpeechAlertRequest(
            message = "Warning! Vehicle very close, 0.6 meters, directly ahead.",
            signature = "vehicle_center_critical",
            priority = SpeechPriority.CRITICAL,
            timestampMs = 1500L
        )
        assertEquals(
            SpeechPriorityScheduler.DispatchAction.INTERRUPT_AND_SPEAK_NOW,
            scheduler.evaluateIncoming(critReq, settings, isSpeakingNow = true, nowMs = 1500L)
        )
    }
}
