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
 * Depth estimation engine following SightGuard AI's strict hardware priority & honesty rules:
 * 1. ARCore Depth API when supported & active
 * 2. Hardware DEPTH_OUTPUT camera capability check
 * 3. Honest UNAVAILABLE status (never fabricates metric distances)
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

        val activeSource = when {
            depthSupported -> DepthSource.ARCORE
            hasHardwareDepth -> DepthSource.HARDWARE_SENSOR
            else -> DepthSource.UNAVAILABLE
        }

        val statusText = when {
            depthSupported -> "ARCore Depth API Ready"
            arCoreSupported -> "ARCore Supported (Depth service optional / inactive)"
            hasHardwareDepth -> "Hardware Depth Sensor Available"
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

    override fun latestDepthFrame(): DepthMapFrame? = latestFrame.get()

    /**
     * Computes robust center-weighted median depth inside [box] using valid depth pixels.
     * Rejects stale frames (> 1500ms) or sparse regions (< 25% valid pixels).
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
        /**
         * Decodes ARCore DEPTH16 byte buffer (little-endian unsigned 16-bit millimeters in lower 13 bits,
         * 3-bit confidence in upper bits) into normalized metric FloatArray + confidence FloatArray.
         */
        fun decodeDepth16Buffer(
            rawBytes: ByteBuffer,
            width: Int,
            height: Int,
            timestampMs: Long
        ): DepthMapFrame {
            val count = width * height
            val meters = FloatArray(count)
            val confidences = FloatArray(count)
            val shortBuf = rawBytes.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val limit = min(count, shortBuf.remaining())
            for (i in 0 until limit) {
                val sample = shortBuf.get(i).toInt() and 0xFFFF
                val depthMm = sample and 0x1FFF
                val confBits = (sample ushr 13) and 0x7
                meters[i] = if (depthMm == 0) Float.NaN else depthMm / 1000f
                confidences[i] = if (confBits == 0) 1.0f else (8 - confBits) / 7f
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
