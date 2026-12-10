package com.example.core.camera

import android.content.Context
import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.ai.depth.ArCoreDepthEngine
import com.example.domain.model.DepthMapFrame
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.NotYetAvailableException
import com.google.ar.core.exceptions.NotTrackingException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class ArCoreCameraSurface(
    context: Context,
    private val session: Session,
    private val lifecycleOwner: LifecycleOwner,
    private val inferenceExecutor: ExecutorService,
    private val targetIntervalMs: () -> Long,
    private val analysisEnabled: () -> Boolean,
    private val onCameraFrameTick: () -> Unit,
    private val onFrameReady: suspend (Bitmap, Int, Long, DepthMapFrame?) -> Unit,
    private val onSessionReady: () -> Unit,
    private val onCameraError: (String) -> Unit
) : GLSurfaceView(context), DefaultLifecycleObserver {

    private val renderer = CameraRenderer(context)
    private var observingLifecycle = false
    private var lastTickMs = 0L

    init {
        setEGLContextClientVersion(2)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        lifecycleOwner.lifecycle.addObserver(this)
        observingLifecycle = true
    }

    override fun onResume(owner: LifecycleOwner) = resumeCamera()

    override fun onPause(owner: LifecycleOwner) = pauseCamera()

    fun resumeCamera() {
        try {
            session.resume()
            onResume()
            renderer.setSessionRunning(true)
            onSessionReady()
        } catch (error: CameraNotAvailableException) {
            Log.e(TAG, "ARCore camera could not resume.", error)
            onCameraError("Depth camera is unavailable. Restart the camera to try again.")
        } catch (error: RuntimeException) {
            Log.e(TAG, "ARCore session could not resume.", error)
            onCameraError("Depth camera could not start.")
        }
    }

    fun pauseCamera() {
        renderer.setSessionRunning(false)
        onPause()
        try {
            session.pause()
        } catch (error: RuntimeException) {
            Log.w(TAG, "ARCore session was already paused.", error)
        }
    }

    fun dispose() {
        if (observingLifecycle) {
            lifecycleOwner.lifecycle.removeObserver(this)
            observingLifecycle = false
        }
        pauseCamera()
        session.close()
    }

    private inner class CameraRenderer(private val context: Context) : Renderer {
        private val sessionRunning = AtomicBoolean(false)
        private val processingFrame = AtomicBoolean(false)
        private val positions = floatBuffer(
            floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        )
        private val textureCoordinates = FloatArray(8)
        private val textureBuffer = floatBuffer(FloatArray(8))
        private val displayCoordinates = floatArrayOf(
            -1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f
        )
        private var textureId = 0
        private var program = 0
        private var viewportWidth = 0
        private var viewportHeight = 0
        private var lastInferenceMs = 0L
        private var reportedCameraFailure = false

        fun setSessionRunning(running: Boolean) {
            sessionRunning.set(running)
        }

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            textureId = createCameraTexture()
            session.setCameraTextureNames(intArrayOf(textureId))
            program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            viewportWidth = width
            viewportHeight = height
            GLES20.glViewport(0, 0, width, height)
        }

        override fun onDrawFrame(gl: GL10?) {
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
            if (!sessionRunning.get() || viewportWidth == 0 || viewportHeight == 0) return

            try {
                session.setDisplayGeometry(
                    this@ArCoreCameraSurface.display?.rotation ?: Surface.ROTATION_0,
                    viewportWidth,
                    viewportHeight
                )
                val frame = session.update()
                frame.transformCoordinates2d(
                    Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
                    displayCoordinates,
                    Coordinates2d.TEXTURE_NORMALIZED,
                    textureCoordinates
                )
                drawCameraBackground()
                captureFrameIfDue(frame)
                reportedCameraFailure = false
            } catch (error: CameraNotAvailableException) {
                reportCameraFailure("Depth camera is no longer available.")
            } catch (error: RuntimeException) {
                if (sessionRunning.get() && !reportedCameraFailure) {
                    Log.e(TAG, "ARCore frame update failed.", error)
                    reportCameraFailure("Depth camera stopped. Restart the camera to try again.")
                }
            }
        }

        private fun captureFrameIfDue(frame: Frame) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastTickMs >= 33L) {
                lastTickMs = now
                onCameraFrameTick()
            }
            if (!analysisEnabled() || now - lastInferenceMs < targetIntervalMs()) return
            if (!processingFrame.compareAndSet(false, true)) return

            val cameraImage = try {
                frame.acquireCameraImage()
            } catch (_: NotYetAvailableException) {
                processingFrame.set(false)
                return
            }
            val depthImage = try {
                frame.acquireRawDepthImage16Bits()
            } catch (_: NotYetAvailableException) {
                null
            } catch (_: NotTrackingException) {
                null
            }
            val confidenceImage = try {
                frame.acquireRawDepthConfidenceImage()
            } catch (_: NotYetAvailableException) {
                null
            } catch (_: NotTrackingException) {
                null
            }

            try {
                val cameraPlanes = cameraImage.planes.map(::copyPlane)
                val depthPlane = depthImage?.planes?.firstOrNull()?.let(::copyPlane)
                val confidencePlane = confidenceImage?.planes?.firstOrNull()?.let(::copyPlane)
                val width = cameraImage.width
                val height = cameraImage.height
                val depthWidth = depthImage?.width ?: 0
                val depthHeight = depthImage?.height ?: 0
                val rotationDegrees = cameraRotationDegrees()
                val timestampMs = System.currentTimeMillis()
                lastInferenceMs = now

                inferenceExecutor.execute {
                    try {
                        val bitmap = cameraImageToBitmap(width, height, cameraPlanes)
                        val uprightBitmap = rotateBitmap(bitmap, rotationDegrees)
                        if (uprightBitmap !== bitmap && !bitmap.isRecycled) bitmap.recycle()

                        val depthFrame = if (depthPlane != null && confidencePlane != null) {
                            val decoded = ArCoreDepthEngine.decodeDepth16Buffer(
                                rawBytes = ByteBuffer.wrap(depthPlane.bytes),
                                width = depthWidth,
                                height = depthHeight,
                                timestampMs = timestampMs,
                                rowStrideBytes = depthPlane.rowStride,
                                pixelStrideBytes = depthPlane.pixelStride,
                                confidenceBytes = ByteBuffer.wrap(confidencePlane.bytes),
                                confidenceRowStrideBytes = confidencePlane.rowStride,
                                confidencePixelStrideBytes = confidencePlane.pixelStride
                            )
                            rotateDepthFrame(decoded, rotationDegrees)
                        } else {
                            null
                        }

                        try {
                            kotlinx.coroutines.runBlocking {
                                onFrameReady(uprightBitmap, rotationDegrees, timestampMs, depthFrame)
                            }
                        } finally {
                            if (!uprightBitmap.isRecycled) uprightBitmap.recycle()
                        }
                    } catch (error: Exception) {
                        Log.e(TAG, "ARCore camera frame processing failed.", error)
                    } finally {
                        processingFrame.set(false)
                    }
                }
            } catch (error: RuntimeException) {
                processingFrame.set(false)
                throw error
            } finally {
                cameraImage.close()
                depthImage?.close()
                confidenceImage?.close()
            }
        }

        private fun cameraRotationDegrees(): Int {
            return try {
                val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val cameraId = session.cameraConfig.cameraId
                val characteristics = manager.getCameraCharacteristics(cameraId)
                val sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
                val displayDegrees = when (
                    this@ArCoreCameraSurface.display?.rotation ?: Surface.ROTATION_0
                ) {
                    Surface.ROTATION_90 -> 90
                    Surface.ROTATION_180 -> 180
                    Surface.ROTATION_270 -> 270
                    else -> 0
                }
                (sensorOrientation - displayDegrees + 360) % 360
            } catch (error: Exception) {
                Log.w(TAG, "Could not determine camera image rotation.", error)
                0
            }
        }

        private fun drawCameraBackground() {
            GLES20.glUseProgram(program)
            val positionLocation = GLES20.glGetAttribLocation(program, "a_Position")
            val textureLocation = GLES20.glGetAttribLocation(program, "a_TexCoord")
            val samplerLocation = GLES20.glGetUniformLocation(program, "u_Texture")

            positions.position(0)
            GLES20.glEnableVertexAttribArray(positionLocation)
            GLES20.glVertexAttribPointer(positionLocation, 2, GLES20.GL_FLOAT, false, 0, positions)

            textureBuffer.clear()
            textureBuffer.put(textureCoordinates)
            textureBuffer.position(0)
            GLES20.glEnableVertexAttribArray(textureLocation)
            GLES20.glVertexAttribPointer(textureLocation, 2, GLES20.GL_FLOAT, false, 0, textureBuffer)

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
            GLES20.glUniform1i(samplerLocation, 0)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glDisableVertexAttribArray(positionLocation)
            GLES20.glDisableVertexAttribArray(textureLocation)
        }

        private fun reportCameraFailure(message: String) {
            if (reportedCameraFailure) return
            reportedCameraFailure = true
            onCameraError(message)
        }
    }

    private data class PlaneBytes(
        val bytes: ByteArray,
        val rowStride: Int,
        val pixelStride: Int
    )

    private fun copyPlane(plane: android.media.Image.Plane): PlaneBytes {
        val buffer = plane.buffer.duplicate()
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        return PlaneBytes(bytes, plane.rowStride, plane.pixelStride)
    }

    private fun cameraImageToBitmap(
        width: Int,
        height: Int,
        planes: List<PlaneBytes>
    ): Bitmap {
        require(planes.size >= 3) { "ARCore camera image did not contain three YUV planes." }
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]
        val pixels = IntArray(width * height)
        for (row in 0 until height) {
            val yRowStart = row * yPlane.rowStride
            val uRowStart = (row / 2) * uPlane.rowStride
            val vRowStart = (row / 2) * vPlane.rowStride
            for (column in 0 until width) {
                val y = (yPlane.bytes[yRowStart + column * yPlane.pixelStride].toInt() and 0xFF) - 16
                val u = (uPlane.bytes[uRowStart + (column / 2) * uPlane.pixelStride].toInt() and 0xFF) - 128
                val v = (vPlane.bytes[vRowStart + (column / 2) * vPlane.pixelStride].toInt() and 0xFF) - 128
                val luminance = (y.coerceAtLeast(0) * 1192)
                val red = ((luminance + 1634 * v) shr 10).coerceIn(0, 255)
                val green = ((luminance - 833 * v - 400 * u) shr 10).coerceIn(0, 255)
                val blue = ((luminance + 2066 * u) shr 10).coerceIn(0, 255)
                pixels[row * width + column] =
                    (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun rotateBitmap(source: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees == 0) return source
        val matrix = android.graphics.Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun rotateDepthFrame(frame: DepthMapFrame, rotationDegrees: Int): DepthMapFrame {
        val rotation = (rotationDegrees % 360 + 360) % 360
        if (rotation == 0) return frame
        val source = requireNotNull(frame.depthMetersBuffer)
        val confidence = frame.confidenceBuffer
        val swapDimensions = rotation == 90 || rotation == 270
        val width = if (swapDimensions) frame.height else frame.width
        val height = if (swapDimensions) frame.width else frame.height
        val rotated = FloatArray(source.size)
        val rotatedConfidence = confidence?.let { FloatArray(it.size) }
        for (y in 0 until frame.height) {
            for (x in 0 until frame.width) {
                val (targetX, targetY) = when (rotation) {
                    90 -> (frame.height - 1 - y) to x
                    180 -> (frame.width - 1 - x) to (frame.height - 1 - y)
                    270 -> y to (frame.width - 1 - x)
                    else -> x to y
                }
                val sourceIndex = y * frame.width + x
                val targetIndex = targetY * width + targetX
                rotated[targetIndex] = source[sourceIndex]
                if (confidence != null && rotatedConfidence != null) {
                    rotatedConfidence[targetIndex] = confidence[sourceIndex]
                }
            }
        }
        return frame.copy(
            width = width,
            height = height,
            depthMetersBuffer = rotated,
            confidenceBuffer = rotatedConfidence
        )
    }

    private fun createCameraTexture(): Int {
        val texture = IntArray(1)
        GLES20.glGenTextures(1, texture, 0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture[0])
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_MIN_FILTER,
            GLES20.GL_LINEAR
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_MAG_FILTER,
            GLES20.GL_LINEAR
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_WRAP_S,
            GLES20.GL_CLAMP_TO_EDGE
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_WRAP_T,
            GLES20.GL_CLAMP_TO_EDGE
        )
        return texture[0]
    }

    private fun createProgram(vertexShader: String, fragmentShader: String): Int {
        val vertex = compileShader(GLES20.GL_VERTEX_SHADER, vertexShader)
        val fragment = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentShader)
        val programId = GLES20.glCreateProgram()
        GLES20.glAttachShader(programId, vertex)
        GLES20.glAttachShader(programId, fragment)
        GLES20.glLinkProgram(programId)
        val status = IntArray(1)
        GLES20.glGetProgramiv(programId, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) {
            "Camera preview shader linking failed: ${GLES20.glGetProgramInfoLog(programId)}"
        }
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        return programId
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) {
            "Camera preview shader compilation failed: ${GLES20.glGetShaderInfoLog(shader)}"
        }
        return shader
    }

    private fun floatBuffer(values: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(values); position(0) }

    companion object {
        private const val TAG = "ArCoreCameraSurface"
        private const val VERTEX_SHADER = """
            attribute vec2 a_Position;
            attribute vec2 a_TexCoord;
            varying vec2 v_TexCoord;
            void main() {
                gl_Position = vec4(a_Position, 0.0, 1.0);
                v_TexCoord = a_TexCoord;
            }
        """
        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES u_Texture;
            varying vec2 v_TexCoord;
            void main() {
                gl_FragColor = texture2D(u_Texture, v_TexCoord);
            }
        """
    }
}
