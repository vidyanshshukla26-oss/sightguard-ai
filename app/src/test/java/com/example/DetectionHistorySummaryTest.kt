package com.example

import com.example.data.local.DetectionEventEntity
import com.example.data.local.DetectionHistorySummary
import com.example.data.local.summarizeDetectionHistory
import org.junit.Assert.assertEquals
import org.junit.Test

class DetectionHistorySummaryTest {
    @Test
    fun `counts each saved severity and preserves unknown labels in other`() {
        val summary = summarizeDetectionHistory(
            listOf(
                event("CRITICAL"),
                event("HIGH RISK"),
                event("MODERATE"),
                event("LOW"),
                event("Unknown"),
                event("high risk")
            )
        )

        assertEquals(DetectionHistorySummary(critical = 1, highRisk = 2, moderate = 1, low = 1, other = 1), summary)
    }

    @Test
    fun `empty history has zero counts`() {
        assertEquals(DetectionHistorySummary(), summarizeDetectionHistory(emptyList()))
    }

    private fun event(dangerLevel: String) = DetectionEventEntity(
        category = "Object",
        direction = "AHEAD",
        distanceMeters = null,
        dangerLevel = dangerLevel,
        timestampMs = 0L
    )
}
