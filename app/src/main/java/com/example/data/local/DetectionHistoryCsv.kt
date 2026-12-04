package com.example.data.local

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DetectionHistoryCsv {
    fun encode(events: List<DetectionEventEntity>): String {
        val timestampFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return buildString {
            append("category,direction,distance_m,danger_level,timestamp_utc\r\n")
            events.forEach { event ->
                val distance = event.distanceMeters?.let { String.format(Locale.US, "%.2f", it) }.orEmpty()
                append(
                    listOf(
                        event.category,
                        event.direction,
                        distance,
                        event.dangerLevel,
                        timestampFormatter.format(Date(event.timestampMs))
                    ).joinToString(",") { it.toCsvCell() }
                )
                append("\r\n")
            }
        }
    }

    private fun String.toCsvCell(): String {
        val safeValue = if (trimStart().firstOrNull()?.let { it in "=+-@" } == true) {
            "'$this"
        } else {
            this
        }
        return "\"${safeValue.replace("\"", "\"\"")}\""
    }
}
