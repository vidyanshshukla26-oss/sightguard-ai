package com.example.safety.prioritization

import com.example.ai.detection.ClassCatalog
import com.example.domain.model.DangerLevel
import com.example.domain.model.FusedObstacle
import com.example.domain.model.HorizontalDirection
import com.example.domain.model.MotionTrend
import com.example.domain.model.SafetySettings

/**
 * Assigns dynamic [DangerLevel] and weighted hazard scores across all tracked obstacles
 * using distance (when reliably measured), bounding-box prominence, center-path alignment,
 * category risk weight, tracking persistence, and approaching motion.
 */
class HazardPrioritizationEngine {

    data class PrioritizedResult(
        val obstacles: List<FusedObstacle>,
        val primaryHazard: FusedObstacle?
    )

    fun evaluate(
        obstacles: List<FusedObstacle>,
        settings: SafetySettings
    ): PrioritizedResult {
        if (obstacles.isEmpty()) {
            return PrioritizedResult(emptyList(), null)
        }

        val scored = obstacles.map { obs ->
            val danger = classifyDanger(obs, settings)
            val score = computeWeightedScore(obs, danger, settings)
            obs.copy(
                dangerLevel = danger,
                hazardScore = score
            )
        }.sortedWith(
            compareByDescending<FusedObstacle> { it.dangerLevel.priorityWeight }
                .thenByDescending { it.hazardScore }
        )

        return PrioritizedResult(
            obstacles = scored,
            primaryHazard = scored.firstOrNull()
        )
    }

    fun classifyDanger(obstacle: FusedObstacle, settings: SafetySettings): DangerLevel {
        val dist = obstacle.distanceMeters
        val sens = settings.sensitivityMultiplier.coerceIn(0.6f, 1.5f)
        val criticalThresh = settings.criticalDistanceMeters * sens
        val highThresh = settings.highDistanceMeters * sens
        val moderateThresh = settings.moderateDistanceMeters * sens

        if (dist != null && obstacle.isDistanceReliable) {
            val approachingOffset = if (obstacle.motionTrend == MotionTrend.APPROACHING) 0.35f else 0f
            val effectiveDist = (dist - approachingOffset).coerceAtLeast(0f)
            return when {
                effectiveDist <= criticalThresh -> DangerLevel.CRITICAL
                effectiveDist <= highThresh -> DangerLevel.HIGH
                effectiveDist <= moderateThresh -> DangerLevel.MODERATE
                else -> DangerLevel.LOW
            }
        }

        // Honest degraded fallback when metric depth is unavailable:
        // Classify conservatively by angular size + center path + category risk without inventing meters.
        val area = obstacle.boundingBox.area
        val inCenter = obstacle.direction == HorizontalDirection.CENTER
        val highRiskCategory = ClassCatalog.isHighMotionHazard(obstacle.label) ||
            obstacle.label.equals("Stairs", ignoreCase = true)

        return when {
            area >= 0.48f && inCenter -> DangerLevel.HIGH
            area >= 0.30f && (inCenter || highRiskCategory) -> DangerLevel.MODERATE
            else -> DangerLevel.LOW
        }
    }

    private fun computeWeightedScore(
        obstacle: FusedObstacle,
        danger: DangerLevel,
        settings: SafetySettings
    ): Float {
        val distFactor = if (obstacle.distanceMeters != null && obstacle.isDistanceReliable) {
            (10f / (obstacle.distanceMeters + 0.35f)).coerceIn(0.5f, 20f)
        } else {
            (obstacle.boundingBox.area * 12f).coerceIn(0.5f, 8f)
        }

        val directionWeight = when (obstacle.direction) {
            HorizontalDirection.CENTER -> 1.45f
            HorizontalDirection.LEFT, HorizontalDirection.RIGHT -> 1.0f
        }

        val categoryWeight = ClassCatalog.riskWeightFor(obstacle.label)
        val motionWeight = when (obstacle.motionTrend) {
            MotionTrend.APPROACHING -> 1.55f
            MotionTrend.STATIONARY -> 1.0f
            MotionTrend.RECEDING -> 0.70f
            MotionTrend.UNKNOWN -> 0.95f
        }

        val persistenceBonus = (1f + (obstacle.consecutiveFrames.coerceAtMost(6) * 0.06f))
        val confidenceFactor = obstacle.confidence.coerceIn(0.3f, 1.0f)
        val tierBase = danger.priorityWeight * 25f

        return (tierBase + distFactor * directionWeight * categoryWeight * motionWeight * persistenceBonus * confidenceFactor) *
            settings.sensitivityMultiplier
    }
}
