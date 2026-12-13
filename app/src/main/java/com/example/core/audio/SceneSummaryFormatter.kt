package com.example.core.audio

import com.example.domain.model.FusedObstacle

object SceneSummaryFormatter {
    private const val MAX_SUMMARY_OBSTACLES = 3

    fun format(obstacles: List<FusedObstacle>, useFineDirection: Boolean): String {
        if (obstacles.isEmpty()) return "No obstacles are currently detected in view."

        val lead = when (obstacles.size) {
            1 -> "One obstacle detected."
            else -> "${obstacles.size} obstacles detected."
        }
        val details = obstacles
            .take(MAX_SUMMARY_OBSTACLES)
            .joinToString(separator = " ") {
                SpeechAlertManager.formatObstacleAnnouncement(it, useFineDirection)
            }
        val additionalCount = obstacles.size - MAX_SUMMARY_OBSTACLES
        val additional = if (additionalCount > 0) " $additionalCount more detected." else ""
        return "$lead $details$additional"
    }
}
