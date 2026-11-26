package com.example.domain.model

import kotlin.math.max
import kotlin.math.min

/**
 * Normalized bounding box in image coordinates [0f..1f].
 */
data class NormalizedBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val area: Float get() = width * height
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun clamped(): NormalizedBox {
        val l = left.coerceIn(0f, 1f)
        val t = top.coerceIn(0f, 1f)
        val r = right.coerceIn(l, 1f)
        val b = bottom.coerceIn(t, 1f)
        return NormalizedBox(l, t, r, b)
    }

    fun mirroredHorizontally(): NormalizedBox = NormalizedBox(
        left = (1f - right).coerceIn(0f, 1f),
        top = top.coerceIn(0f, 1f),
        right = (1f - left).coerceIn(0f, 1f),
        bottom = bottom.coerceIn(0f, 1f)
    )

    fun iou(other: NormalizedBox): Float {
        val interLeft = max(left, other.left)
        val interTop = max(top, other.top)
        val interRight = min(right, other.right)
        val interBottom = min(bottom, other.bottom)
        val interWidth = (interRight - interLeft).coerceAtLeast(0f)
        val interHeight = (interBottom - interTop).coerceAtLeast(0f)
        val interArea = interWidth * interHeight
        val unionArea = area + other.area - interArea
        return if (unionArea <= 1e-6f) 0f else (interArea / unionArea).coerceIn(0f, 1f)
    }
}

enum class DetectionSource {
    ML_KIT,
    IMAGE_LABELER,
    YOLO_LITERT
}

data class DetectedObject(
    val rawId: Int? = null,
    val label: String,
    val confidence: Float,
    val boundingBox: NormalizedBox,
    val source: DetectionSource,
    val timestampMs: Long
)

enum class DepthSource {
    ARCORE,
    HARDWARE_SENSOR,
    CALIBRATED_FALLBACK,
    UNAVAILABLE
}

data class DepthMapFrame(
    val width: Int,
    val height: Int,
    val timestampMs: Long,
    val source: DepthSource,
    val depthMetersBuffer: FloatArray? = null,
    val confidenceBuffer: FloatArray? = null
) {
    val isAvailable: Boolean
        get() = source != DepthSource.UNAVAILABLE &&
            depthMetersBuffer != null &&
            width > 0 &&
            height > 0 &&
            depthMetersBuffer.size == width * height
}

data class DepthMeasurement(
    val depthAvailable: Boolean,
    val distanceMeters: Float?,
    val confidence: Float,
    val validPixelRatio: Float,
    val source: DepthSource
)

enum class HorizontalDirection(val spokenLabel: String) {
    LEFT("on your left"),
    CENTER("ahead"),
    RIGHT("on your right")
}

enum class FineDirectionZone(val spokenPhrase: String, val hudBadge: String) {
    FAR_LEFT("far left", "FAR LEFT"),
    SLIGHTLY_LEFT("slightly left", "SLIGHTLY LEFT"),
    DIRECTLY_AHEAD("directly ahead", "DIRECTLY AHEAD"),
    SLIGHTLY_RIGHT("slightly right", "SLIGHTLY RIGHT"),
    FAR_RIGHT("far right", "FAR RIGHT")
}

enum class MotionTrend(val spokenPhrase: String?) {
    APPROACHING("approaching"),
    STATIONARY(null),
    RECEDING("moving away"),
    UNKNOWN(null)
}

enum class DangerLevel(val priorityWeight: Int, val hudLabel: String) {
    CRITICAL(4, "CRITICAL"),
    HIGH(3, "HIGH RISK"),
    MODERATE(2, "MODERATE"),
    LOW(1, "LOW")
}

data class FusedObstacle(
    val trackId: Int,
    val label: String,
    val confidence: Float,
    val boundingBox: NormalizedBox,
    val distanceMeters: Float?,
    val depthConfidence: Float,
    val depthSource: DepthSource,
    val direction: HorizontalDirection,
    val fineZone: FineDirectionZone,
    val motionTrend: MotionTrend,
    val dangerLevel: DangerLevel,
    val hazardScore: Float,
    val consecutiveFrames: Int,
    val timestampMs: Long
) {
    val isDistanceReliable: Boolean
        get() = distanceMeters != null && depthSource != DepthSource.UNAVAILABLE && depthConfidence >= 0.35f
}

data class SafetySettings(
    val criticalDistanceMeters: Float = 0.8f,
    val highDistanceMeters: Float = 1.5f,
    val moderateDistanceMeters: Float = 2.5f,
    val minConfidenceThreshold: Float = 0.45f,
    val sensitivityMultiplier: Float = 1.0f,
    val targetInferenceFps: Int = 12,
    val autoStartAssistance: Boolean = true,
    val hapticAlertsEnabled: Boolean = true,
    val fineDirectionalZones: Boolean = true,
    val preferFrontCamera: Boolean = false,
    val saveDetectionHistory: Boolean = false,
    val useCustomYoloModelWhenPresent: Boolean = true,
    val enabledCategories: Set<String> = emptySet() // empty = all catalog categories enabled
)

data class AudioSettings(
    val speechEnabled: Boolean = true,
    val speechRate: Float = 1.05f,
    val speechVolume: Float = 1.0f,
    val selectedVoiceName: String = "",
    val languageTag: String = "en-US",
    val alertDebounceMs: Long = 2200L,
    val duplicateSuppressionMs: Long = 4500L,
    val criticalInterruptEnabled: Boolean = true,
    val useGeminiTtsForCompanion: Boolean = false
)

data class AccessibilitySettings(
    val highContrastHud: Boolean = false,
    val largeHudText: Boolean = false,
    val simplifiedHud: Boolean = false,
    val voiceConfirmations: Boolean = true
)

data class DiagnosticsSnapshot(
    val cameraFps: Float = 0f,
    val inferenceFps: Float = 0f,
    val averageLatencyMs: Long = 0L,
    val detectionBackend: String = "ML Kit Offline",
    val customYoloModelStatus: String = "Not installed (slot ready)",
    val depthBackendStatus: String = "Checking...",
    val arCoreSupported: Boolean = false,
    val isThermalThrottled: Boolean = false,
    val thermalStatusLabel: String = "NORMAL",
    val memoryUsedMb: Long = 0L,
    val memoryMaxMb: Long = 0L,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val isOnline: Boolean = false
)

enum class CompanionMode(val label: String, val description: String) {
    FAST("Fast", "Low-latency quick replies"),
    STANDARD("Standard", "Balanced multimodal assistant"),
    DEEP_THINK("Deep Think", "High-reasoning safety & spatial planning"),
    MAPS_GROUNDING("Maps", "Real-world nearby places & routes")
}

data class CompanionMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val mode: CompanionMode,
    val hasImageAttachment: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

sealed interface AiResultState {
    data object Idle : AiResultState
    data object Loading : AiResultState
    data class Streaming(val partialText: String) : AiResultState
    data class Success(val text: String) : AiResultState
    data class Error(val message: String) : AiResultState
}
