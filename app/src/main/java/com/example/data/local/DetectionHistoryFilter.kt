package com.example.data.local

enum class DetectionHistoryFilter(val label: String, private val dangerLabel: String?) {
    ALL("ALL", null),
    CRITICAL("CRITICAL", "CRITICAL"),
    HIGH("HIGH", "HIGH RISK"),
    MODERATE("MODERATE", "MODERATE"),
    LOW("LOW", "LOW");

    fun apply(events: List<DetectionEventEntity>): List<DetectionEventEntity> {
        if (dangerLabel == null) return events
        return events.filter { it.dangerLevel.equals(dangerLabel, ignoreCase = true) }
    }
}
