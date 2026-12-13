package com.example

import com.example.core.audio.SceneSummaryFormatter
import com.example.domain.model.DangerLevel
import com.example.domain.model.DepthSource
import com.example.domain.model.FineDirectionZone
import com.example.domain.model.FusedObstacle
import com.example.domain.model.HorizontalDirection
import com.example.domain.model.MotionTrend
import com.example.domain.model.NormalizedBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneSummaryFormatterTest {
    @Test
    fun `empty scene is explicitly reported`() {
        assertEquals(
            "No obstacles are currently detected in view.",
            SceneSummaryFormatter.format(emptyList(), useFineDirection = true)
        )
    }

    @Test
    fun `scene summary limits details and never invents missing distances`() {
        val obstacles = listOf(
            obstacle("Chair", 1.2f, DepthSource.ARCORE, DangerLevel.CRITICAL),
            obstacle("Person", null, DepthSource.UNAVAILABLE, DangerLevel.HIGH),
            obstacle("Table", 2f, DepthSource.ARCORE, DangerLevel.MODERATE),
            obstacle("Bicycle", null, DepthSource.UNAVAILABLE, DangerLevel.LOW)
        )

        val summary = SceneSummaryFormatter.format(obstacles, useFineDirection = true)

        assertTrue(summary.startsWith("4 obstacles detected."))
        assertTrue(summary.contains("Chair very close, 1.2 meters"))
        assertTrue(summary.contains("Person detected directly ahead. Distance unavailable."))
        assertTrue(summary.contains("1 more detected."))
        assertFalse(summary.contains("Bicycle"))
    }

    private fun obstacle(
        label: String,
        distance: Float?,
        source: DepthSource,
        danger: DangerLevel
    ) = FusedObstacle(
        trackId = label.hashCode(),
        label = label,
        confidence = 0.9f,
        boundingBox = NormalizedBox(0.2f, 0.2f, 0.5f, 0.6f),
        distanceMeters = distance,
        depthConfidence = if (distance == null) 0f else 0.9f,
        depthSource = source,
        direction = HorizontalDirection.CENTER,
        fineZone = FineDirectionZone.DIRECTLY_AHEAD,
        motionTrend = MotionTrend.STATIONARY,
        dangerLevel = danger,
        hazardScore = 1f,
        consecutiveFrames = 2,
        timestampMs = 1000L
    )
}
