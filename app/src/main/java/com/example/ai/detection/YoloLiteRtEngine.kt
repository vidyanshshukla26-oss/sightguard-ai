package com.example.ai.detection

import android.content.Context
import android.graphics.Bitmap
import com.example.domain.model.DetectedObject
import com.example.domain.model.NormalizedBox
import java.io.File

/**
 * Replaceable YOLO / LiteRT custom model adapter slot.
 *
 * Supports custom-trained YOLO11n / YOLOv8n `.tflite` models and class-label manifests placed in
 * `filesDir/models/object_detection/model.tflite` + `labels.txt`.
 *
 * When no model weights are installed locally, [isReady] stays `false` and [statusDetail]
 * accurately informs Diagnostics without fabricating detections. Also provides reusable
 * Non-Maximum Suppression (NMS) and tensor coordinate decoding utilities for custom YOLO outputs.
 */
class YoloLiteRtEngine(private val context: Context) : ObjectDetectionEngine {

    override val engineName: String = "YOLO11n / LiteRT Custom Slot"
    override var isReady: Boolean = false
        private set
    override var statusDetail: String = "No .tflite model installed"
        private set

    private var customLabels: List<String> = ClassCatalog.canonicalCategoryNames()

    fun modelDirectory(): File = File(context.filesDir, "models/object_detection")

    fun modelFile(): File = File(modelDirectory(), "model.tflite")

    fun labelsFile(): File = File(modelDirectory(), "labels.txt")

    override suspend fun initialize(): Boolean {
        val dir = modelDirectory()
        if (!dir.exists()) dir.mkdirs()

        val labels = labelsFile()
        if (labels.exists() && labels.length() > 0L) {
            customLabels = labels.readLines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { ClassCatalog.canonicalCategoryNames() }
        }

        val model = modelFile()
        return if (model.exists() && model.length() > 0L) {
            // Model weights detected on disk; ready for LiteRT Interpreter binding when native runtime is linked.
            isReady = false
            statusDetail = "Model file detected (${model.length() / 1024} KB); bind LiteRT interpreter runtime to activate"
            false
        } else {
            isReady = false
            statusDetail = "Model slot ready (awaiting model.tflite in ${dir.name})"
            false
        }
    }

    override suspend fun detect(
        bitmap: Bitmap,
        rotationDegrees: Int,
        timestampMs: Long,
        confidenceThreshold: Float
    ): List<DetectedObject> {
        // Never fabricate detections if no model interpreter is active.
        return emptyList()
    }

    override fun close() {
        isReady = false
    }

    companion object {
        /**
         * Performs standard greedy Non-Maximum Suppression (NMS) over candidate detections.
         * Used both by custom YOLO post-processing and multi-detector fusion.
         */
        fun applyNms(
            candidates: List<DetectedObject>,
            iouThreshold: Float = 0.45f,
            maxDetections: Int = 20
        ): List<DetectedObject> {
            if (candidates.isEmpty()) return emptyList()
            val sorted = candidates.sortedByDescending { it.confidence }
            val selected = mutableListOf<DetectedObject>()

            for (candidate in sorted) {
                if (selected.size >= maxDetections) break
                val overlapsHigher = selected.any { kept ->
                    kept.boundingBox.iou(candidate.boundingBox) > iouThreshold
                }
                if (!overlapsHigher) {
                    selected.add(candidate)
                }
            }
            return selected
        }

        /**
         * Converts raw YOLO center-format [cx, cy, w, h] pixel or normalized predictions
         * into clamped normalized bounding boxes [0..1].
         */
        fun decodeCenterBox(
            cx: Float,
            cy: Float,
            w: Float,
            h: Float,
            inputWidth: Float,
            inputHeight: Float
        ): NormalizedBox {
            val normCx = if (cx > 1.5f && inputWidth > 0f) cx / inputWidth else cx
            val normCy = if (cy > 1.5f && inputHeight > 0f) cy / inputHeight else cy
            val normW = if (w > 1.5f && inputWidth > 0f) w / inputWidth else w
            val normH = if (h > 1.5f && inputHeight > 0f) h / inputHeight else h
            return NormalizedBox(
                left = normCx - normW * 0.5f,
                top = normCy - normH * 0.5f,
                right = normCx + normW * 0.5f,
                bottom = normCy + normH * 0.5f
            ).clamped()
        }
    }
}
