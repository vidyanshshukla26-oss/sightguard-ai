package com.example.ai.detection

import android.graphics.Bitmap
import com.example.domain.model.DetectedObject

/**
 * Replaceable abstraction for local on-device object detection engines.
 * Implementations can wrap ML Kit, LiteRT/TFLite YOLO models, or ONNX Runtime Mobile.
 */
interface ObjectDetectionEngine {
    val engineName: String
    val isReady: Boolean
    val statusDetail: String

    suspend fun initialize(): Boolean

    suspend fun detect(
        bitmap: Bitmap,
        rotationDegrees: Int,
        timestampMs: Long,
        confidenceThreshold: Float
    ): List<DetectedObject>

    fun close()
}
