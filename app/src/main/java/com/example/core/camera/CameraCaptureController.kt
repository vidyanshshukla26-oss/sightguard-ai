package com.example.core.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Manages CameraX lifecycle binding with [ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST],
 * non-blocking background frame conversion, torch control, front/rear lens switching,
 * and on-demand single-frame snapshot capture for user-triggered AI scene analysis.
 */
class CameraCaptureController(private val context: Context) {

    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null
    private var boundCamera: Camera? = null

    private val isProcessingFrame = AtomicBoolean(false)
    private val lastAnalyzedMs = AtomicLong(0L)
    private val latestUprightBitmap = AtomicReference<Bitmap?>(null)

    @Volatile
    private var targetIntervalMs: Long = 83L // ~12 FPS default

    @Volatile
    private var analysisEnabled: Boolean = true

    fun setTargetInferenceFps(fps: Int) {
        val safeFps = fps.coerceIn(1, 30)
        targetIntervalMs = (1000L / safeFps)
    }

    fun setAnalysisEnabled(enabled: Boolean) {
        analysisEnabled = enabled
    }

    fun hasFlashUnit(): Boolean {
        return boundCamera?.cameraInfo?.hasFlashUnit() == true
    }

    fun setTorchEnabled(enabled: Boolean): Boolean {
        val camera = boundCamera ?: return false
        if (!camera.cameraInfo.hasFlashUnit()) return false
        return runCatching {
            camera.cameraControl.enableTorch(enabled)
            true
        }.getOrDefault(false)
    }

    /**
     * Returns a copy of the latest in-memory frame ONLY when explicitly requested by the user
     * for one-shot Gemini Scene Analysis. Never stored on disk or uploaded automatically.
     */
    fun captureSingleSnapshotCopy(): Bitmap? {
        val src = latestUprightBitmap.get() ?: return null
        if (src.isRecycled) return null
        return runCatching {
            val scale = minOf(1f, 1024f / maxOf(src.width, src.height))
            if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    src,
                    (src.width * scale).toInt().coerceAtLeast(1),
                    (src.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                src.copy(Bitmap.Config.ARGB_8888, false)
            }
        }.getOrNull()
    }

    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        useFrontCamera: Boolean,
        onCameraFrameTick: () -> Unit,
        onFrameReadyForInference: suspend (Bitmap, Int, Long) -> Unit,
        onCameraError: (String) -> Unit,
        onBound: (hasFlash: Boolean) -> Unit
    ) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                cameraProvider = provider

                val preview = Preview.Builder()
                    .build()
                    .also { it.surfaceProvider = previewView.surfaceProvider }

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()

                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    onCameraFrameTick()
                    processImageProxy(imageProxy, onFrameReadyForInference)
                }

                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                provider.unbindAll()
                val camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    imageAnalysis
                )
                boundCamera = camera
                onBound(camera.cameraInfo.hasFlashUnit())
            } catch (e: Exception) {
                Log.e(TAG, "CameraX bind failed", e)
                onCameraError(e.localizedMessage ?: "Camera unavailable on this device.")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun processImageProxy(
        imageProxy: ImageProxy,
        onFrameReadyForInference: suspend (Bitmap, Int, Long) -> Unit
    ) {
        val now = System.currentTimeMillis()
        if (!analysisEnabled ||
            now - lastAnalyzedMs.get() < targetIntervalMs ||
            !isProcessingFrame.compareAndSet(false, true)
        ) {
            imageProxy.close()
            return
        }

        try {
            val rotation = imageProxy.imageInfo.rotationDegrees
            val rawBitmap = imageProxy.toBitmap()
            val uprightBitmap = rotateBitmapIfNeeded(rawBitmap, rotation)
            if (uprightBitmap !== rawBitmap && !rawBitmap.isRecycled) {
                rawBitmap.recycle()
            }

            val previous = latestUprightBitmap.getAndSet(
                uprightBitmap.copy(Bitmap.Config.ARGB_8888, false)
            )
            if (previous != null && !previous.isRecycled) {
                previous.recycle()
            }

            lastAnalyzedMs.set(now)
            kotlinx.coroutines.runBlocking {
                onFrameReadyForInference(uprightBitmap, rotation, now)
            }
            if (!uprightBitmap.isRecycled) {
                uprightBitmap.recycle()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Frame processing failed", e)
        } finally {
            isProcessingFrame.set(false)
            imageProxy.close()
        }
    }

    private fun rotateBitmapIfNeeded(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    fun release() {
        runCatching { cameraProvider?.unbindAll() }
        boundCamera = null
        latestUprightBitmap.getAndSet(null)?.let { if (!it.isRecycled) it.recycle() }
        analysisExecutor.shutdownNow()
    }

    companion object {
        private const val TAG = "CameraCaptureCtrl"
    }
}
