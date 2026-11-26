package com.example.ai.detection

import android.graphics.Bitmap
import android.graphics.Rect
import com.example.domain.model.DetectedObject
import com.example.domain.model.DetectionSource
import com.example.domain.model.NormalizedBox
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Bundled offline ObjectDetectionEngine backed by ML Kit Object Detection & Tracking
 * plus ML Kit Image Labeling enrichment for uncategorized bounding boxes.
 * Works 100% offline with zero network calls.
 */
class MlKitObjectDetectionEngine : ObjectDetectionEngine {

    override val engineName: String = "ML Kit Offline Detector"
    override var isReady: Boolean = false
        private set
    override var statusDetail: String = "Initializing"
        private set

    private val objectDetector by lazy {
        val options = ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()
        ObjectDetection.getClient(options)
    }

    private val imageLabeler by lazy {
        val options = ImageLabelerOptions.Builder()
            .setConfidenceThreshold(0.50f)
            .build()
        ImageLabeling.getClient(options)
    }

    override suspend fun initialize(): Boolean {
        return try {
            // Trigger lazy initialization cleanly off main thread if needed
            objectDetector
            imageLabeler
            isReady = true
            statusDetail = "Ready (On-Device Bundled)"
            true
        } catch (e: Exception) {
            isReady = false
            statusDetail = "Init error: ${e.localizedMessage ?: "Unknown"}"
            false
        }
    }

    override suspend fun detect(
        bitmap: Bitmap,
        rotationDegrees: Int,
        timestampMs: Long,
        confidenceThreshold: Float
    ): List<DetectedObject> {
        if (!isReady) initialize()
        if (!isReady || bitmap.width <= 0 || bitmap.height <= 0) return emptyList()

        val image = InputImage.fromBitmap(bitmap, 0) // bitmap is already upright
        val detectedObjects = objectDetector.process(image).awaitTask()

        val widthF = bitmap.width.toFloat()
        val heightF = bitmap.height.toFloat()
        val results = mutableListOf<DetectedObject>()

        for (obj in detectedObjects) {
            val box = rectToNormalized(obj.boundingBox, widthF, heightF)
            if (box.area < 0.003f) continue

            val topLabel = obj.labels.maxByOrNull { it.confidence }
            var labelText = topLabel?.text
            var confidence = topLabel?.confidence ?: 0.55f
            var source = DetectionSource.ML_KIT

            // ML Kit's base model returns broad labels ("Home good", "Fashion good", "Place") or empty.
            // Enrich unlabeled/broad boxes by cropping the object ROI through ML Kit's bundled ImageLabeler.
            if (labelText.isNullOrBlank() || isBroadMlKitCategory(labelText)) {
                val cropLabel = labelCropRoi(bitmap, obj.boundingBox)
                if (cropLabel != null && cropLabel.second >= confidenceThreshold) {
                    labelText = cropLabel.first
                    confidence = cropLabel.second
                    source = DetectionSource.IMAGE_LABELER
                } else if (labelText.isNullOrBlank()) {
                    labelText = "Obstacle"
                }
            }

            val canonicalLabel = ClassCatalog.normalizeLabel(labelText)
            if (confidence >= confidenceThreshold) {
                results.add(
                    DetectedObject(
                        rawId = obj.trackingId,
                        label = canonicalLabel,
                        confidence = confidence.coerceIn(0f, 1f),
                        boundingBox = box,
                        source = source,
                        timestampMs = timestampMs
                    )
                )
            }
        }

        // Scene-level image labels do not provide object locations. Do not invent a full-frame
        // bounding box for them: the HUD and hazard logic require a detector-produced box.
        return results
    }

    private suspend fun labelCropRoi(bitmap: Bitmap, rect: Rect): Pair<String, Float>? {
        val left = rect.left.coerceIn(0, bitmap.width - 1)
        val top = rect.top.coerceIn(0, bitmap.height - 1)
        val right = rect.right.coerceIn(left + 1, bitmap.width)
        val bottom = rect.bottom.coerceIn(top + 1, bitmap.height)
        val cropW = right - left
        val cropH = bottom - top
        if (cropW < 32 || cropH < 32) return null

        return try {
            val crop = Bitmap.createBitmap(bitmap, left, top, cropW, cropH)
            try {
                val labels = imageLabeler.process(InputImage.fromBitmap(crop, 0)).awaitTask()
                val best = labels.maxByOrNull { it.confidence }
                if (best != null) best.text to best.confidence else null
            } finally {
                if (crop !== bitmap && !crop.isRecycled) {
                    crop.recycle()
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun isBroadMlKitCategory(label: String): Boolean {
        return label.equals("Home good", ignoreCase = true) ||
            label.equals("Fashion good", ignoreCase = true) ||
            label.equals("Place", ignoreCase = true) ||
            label.equals("Food", ignoreCase = true) ||
            label.equals("Unknown", ignoreCase = true)
    }

    private fun rectToNormalized(rect: Rect, width: Float, height: Float): NormalizedBox {
        return NormalizedBox(
            left = rect.left / width,
            top = rect.top / height,
            right = rect.right / width,
            bottom = rect.bottom / height
        ).clamped()
    }

    override fun close() {
        runCatching { objectDetector.close() }
        runCatching { imageLabeler.close() }
        isReady = false
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { error ->
            if (cont.isActive) cont.resumeWithException(error)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }
}
