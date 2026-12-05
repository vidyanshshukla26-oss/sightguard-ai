package com.example

import com.example.data.local.DetectionEventEntity
import com.example.data.local.DetectionHistoryFilter
import org.junit.Assert.assertEquals
import org.junit.Test

class DetectionHistoryFilterTest {
    @Test
    fun `danger filters match saved labels without changing input order`() {
        val events = listOf(
            event("CRITICAL"),
            event("HIGH RISK"),
            event("MODERATE"),
            event("LOW")
        )

        assertEquals(listOf(events[0]), DetectionHistoryFilter.CRITICAL.apply(events))
        assertEquals(listOf(events[1]), DetectionHistoryFilter.HIGH.apply(events))
        assertEquals(listOf(events[2]), DetectionHistoryFilter.MODERATE.apply(events))
        assertEquals(listOf(events[3]), DetectionHistoryFilter.LOW.apply(events))
        assertEquals(events, DetectionHistoryFilter.ALL.apply(events))
    }

    private fun event(dangerLevel: String) = DetectionEventEntity(
        category = "Object",
        direction = "AHEAD",
        distanceMeters = null,
        dangerLevel = dangerLevel,
        timestampMs = 0L
    )
}
