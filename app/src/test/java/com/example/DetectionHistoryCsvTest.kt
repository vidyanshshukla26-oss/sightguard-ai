package com.example

import com.example.data.local.DetectionEventEntity
import com.example.data.local.DetectionHistoryCsv
import org.junit.Assert.assertEquals
import org.junit.Test

class DetectionHistoryCsvTest {
    @Test
    fun `encodes quoted metadata and leaves unavailable distance empty`() {
        val csv = DetectionHistoryCsv.encode(
            listOf(
                DetectionEventEntity(
                    category = "Chair, \"large\"",
                    direction = "LEFT",
                    distanceMeters = null,
                    dangerLevel = "LOW",
                    timestampMs = 0L
                )
            )
        )

        assertEquals(
            "category,direction,distance_m,danger_level,timestamp_utc\r\n" +
                "\"Chair, \"\"large\"\"\",\"LEFT\",\"\",\"LOW\",\"1970-01-01T00:00:00.000Z\"\r\n",
            csv
        )
    }

    @Test
    fun `neutralizes spreadsheet formulas in text fields`() {
        val csv = DetectionHistoryCsv.encode(
            listOf(
                DetectionEventEntity(
                    category = " =1+1",
                    direction = "CENTER",
                    distanceMeters = 1.25f,
                    dangerLevel = "HIGH",
                    timestampMs = 0L
                )
            )
        )

        assertEquals(
            "category,direction,distance_m,danger_level,timestamp_utc\r\n" +
                "\"' =1+1\",\"CENTER\",\"1.25\",\"HIGH\",\"1970-01-01T00:00:00.000Z\"\r\n",
            csv
        )
    }
}
