package com.example.ai.depth

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.os.Build
import com.example.domain.model.DepthMapFrame
import com.example.domain.model.DepthMeasurement
import com.example.domain.model.DepthSource
import com.example.domain.model.NormalizedBox
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Session
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlin.math.min

/**
 * Supplies measured distance only from an active ARCore depth frame. Hardware capability checks
 * are informational; they do not imply that a live depth stream is available.
 */
class ArCoreDepthEngine(private val context: Context) : DepthEstimationEngine {

    private val latestFrame = AtomicReference<DepthMapFrame?>(null)

    override suspend fun checkAvailability(): DepthAvailabilityStatus {
        val hasHardwareDepth = hasHardwareDepthSensor()
        val arCoreAvailability = runCatching {
            ArCoreApk.getInstance().checkAvailability(context)
        }.getOrNull()

        val arCoreSupported = arCoreAvailability != null &&
            arCoreAvailability != ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE

        var depthSupported = false
        if (arCoreAvailability == ArCoreApk.Availability.SUPPORTED_INSTALLED) {
            depthSupported = runCatching {
                val session = Session(context)
                try {
                    session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
                } finally {
                    session.close()
                }
            }.getOrDefault(false)
        }

        val activeSource = if (depthSupported) DepthSource.ARCORE else DepthSource.UNAVAILABLE

        val statusText = when {
            depthSupported -> "ARCore Depth API Ready"
            arCoreSupported -> "ARCore Supported (Depth service optional / inactive)"
            hasHardwareDepth -> "Hardware depth sensor detected; live depth unavailable"
            else -> "Depth Unavailable on Device"
        }

        return DepthAvailabilityStatus(
            arCoreInstalledOrSupported = arCoreSupported,
            depthApiSupported = depthSupported,
            activeSource = activeSource,
            statusText = statusText
        )
    }

    override fun updateLatestDepthFrame(frame: DepthMapFrame) {
        latestFrame.set(frame)
    }

    override fun clearLatestDepthFrame() {
        latestFrame.set(null)
    }

    override fun latestDepthFrame(): DepthMapFrame? = latestFrame.get()

    /**
     * Computes a robust center-weighted median using the valid depth pixels inside [box].
     * Sparse or low-confidence regions are rejected.
     */
    override fun measureDepthForBox(
        box: NormalizedBox,
        depthFrame: DepthMapFrame?
    ): DepthMeasurement {
        val frame = depthFrame ?: latestFrame.get()
        if (frame == null || !frame.isAvailable || frame.depthMetersBuffer == null) {
            return DepthMeasurement(
                depthAvailable = false,
                distanceMeters = null,
                confidence = 0f,
                validPixelRatio = 0f,
                source = DepthSource.UNAVAILABLE
            )
        }

        val w = frame.width
        val h = frame.height
        val buffer = frame.depthMetersBuffer
        val confBuffer = frame.confidenceBuffer

        // Focus primarily on the inner 60% of the bounding box to avoid background bleed at edges
        val insetX = box.width * 0.20f
        val insetY = box.height * 0.20f
        val xStart = ((box.left + insetX) * w).toInt().coerceIn(0, w - 1)
        val xEnd = ((box.right - insetX) * w).toInt().coerceIn(xStart + 1, w)
        val yStart = ((box.top + insetY) * h).toInt().coerceIn(0, h - 1)
        val yEnd = ((box.bottom - insetY) * h).toInt().coerceIn(yStart + 1, h)

        val totalSamples = max(1, (xEnd - xStart) * (yEnd - yStart))
        val validDistances = ArrayList<Float>(min(totalSamples, 256))
        var confidenceSum = 0f

        val stepX = max(1, (xEnd - xStart) / 16)
        val stepY = max(1, (yEnd - yStart) / 16)
        var sampledCount = 0

        var y = yStart
        while (y < yEnd) {
            var x = xStart
            val rowOffset = y * w
            while (x < xEnd) {
                sampledCount++
                val idx = rowOffset + x
                val d = buffer[idx]
                val c = confBuffer?.getOrNull(idx) ?: 1f
                if (d.isFinite() && d in 0.15f..15.0f && c >= 0.25f) {
                    validDistances.add(d)
                    confidenceSum += c
                }
                x += stepX
            }
            y += stepY
        }

        val validRatio = validDistances.size.toFloat() / max(1, sampledCount).toFloat()
        if (validDistances.size < 4 || validRatio < 0.25f) {
            return DepthMeasurement(
                depthAvailable = false,
                distanceMeters = null,
                confidence = 0f,
                validPixelRatio = validRatio,
                source = frame.source
            )
        }

        validDistances.sort()
        val medianMeters = validDistances[validDistances.size / 2]
        val avgConf = (confidenceSum / validDistances.size).coerceIn(0f, 1f)

        return DepthMeasurement(
            depthAvailable = true,
            distanceMeters = medianMeters,
            confidence = (avgConf * 0.7f + validRatio * 0.3f).coerceIn(0f, 1f),
            validPixelRatio = validRatio,
            source = frame.source
        )
    }

    override fun release() {
        latestFrame.set(null)
    }

    private fun hasHardwareDepthSensor(): Boolean {
        return runCatching {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return false
            manager.cameraIdList.any { id ->
                val chars = manager.getCameraCharacteristics(id)
                val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                    ?: return@any false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT)
                } else {
                    false
                }
            }
        }.getOrDefault(false)
    }

    companion object {
        /** Decodes ARCore raw DEPTH16 millimeters and its optional Y8 confidence plane. */
        fun decodeDepth16Buffer(
            rawBytes: ByteBuffer,
            width: Int,
            height: Int,
            timestampMs: Long,
            rowStrideBytes: Int = width * 2,
            pixelStrideBytes: Int = 2,
            confidenceBytes: ByteBuffer? = null,
            confidenceRowStrideBytes: Int = width,
            confidencePixelStrideBytes: Int = 1
        ): DepthMapFrame {
            require(width > 0 && height > 0) { "Depth image dimensions must be positive." }
            require(rowStrideBytes >= (width - 1) * pixelStrideBytes + 2) {
                "Depth image row stride is smaller than its pixel data."
            }
            require(pixelStrideBytes >= 2) { "DEPTH16 pixels must contain two bytes." }

            val count = width * height
            val meters = FloatArray(count)
            val confidences = FloatArray(count)
            val buffer = rawBytes.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            val baseOffset = buffer.position()
            val limit = buffer.limit()
            val confidenceBuffer = confidenceBytes?.duplicate()
            val confidenceBaseOffset = confidenceBuffer?.position() ?: 0
            val confidenceLimit = confidenceBuffer?.limit() ?: 0
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val offset = baseOffset + y * rowStrideBytes + x * pixelStrideBytes
                    if (offset + 1 >= limit) continue
                    val depthMm = (buffer.get(offset).toInt() and 0xFF) or
                        ((buffer.get(offset + 1).toInt() and 0xFF) shl 8)
                    val index = y * width + x
                    meters[index] = if (depthMm == 0) Float.NaN else depthMm / 1000f
                    val confidenceOffset = confidenceBaseOffset +
                        y * confidenceRowStrideBytes + x * confidencePixelStrideBytes
                    confidences[index] = when {
                        confidenceBuffer == null -> 1f
                        confidenceOffset >= confidenceLimit -> 0f
                        else -> (confidenceBuffer.get(confidenceOffset).toInt() and 0xFF) / 255f
                    }
                }
            }
            return DepthMapFrame(
                width = width,
                height = height,
                timestampMs = timestampMs,
                source = DepthSource.ARCORE,
                depthMetersBuffer = meters,
                confidenceBuffer = confidences
            )
        }
    }
}
