package com.example.data.local

import java.util.Locale

data class DetectionHistorySummary(
    val critical: Int = 0,
    val highRisk: Int = 0,
    val moderate: Int = 0,
    val low: Int = 0,
    val other: Int = 0
)

fun summarizeDetectionHistory(events: List<DetectionEventEntity>): DetectionHistorySummary {
    var critical = 0
    var highRisk = 0
    var moderate = 0
    var low = 0
    var other = 0

    events.forEach { event ->
        when (event.dangerLevel.uppercase(Locale.ROOT)) {
            DetectionHistoryFilter.CRITICAL.dangerLabel -> critical++
            DetectionHistoryFilter.HIGH.dangerLabel -> highRisk++
            DetectionHistoryFilter.MODERATE.dangerLabel -> moderate++
            DetectionHistoryFilter.LOW.dangerLabel -> low++
            else -> other++
        }
    }

    return DetectionHistorySummary(
        critical = critical,
        highRisk = highRisk,
        moderate = moderate,
        low = low,
        other = other
    )
}
