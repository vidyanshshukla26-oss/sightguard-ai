package com.example.core.camera

import android.content.Context
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.camera.view.PreviewView

class CameraPreviewHost(context: Context) : FrameLayout(context) {
    val cameraXPreview = PreviewView(context).apply {
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        scaleType = PreviewView.ScaleType.FILL_CENTER
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
    }

    init {
        addView(cameraXPreview)
    }

    fun showCameraXPreview() {
        if (childCount == 1 && getChildAt(0) === cameraXPreview) return
        removeAllViews()
        addView(cameraXPreview)
    }

    fun showArCorePreview(preview: ArCoreCameraSurface) {
        removeAllViews()
        addView(
            preview,
            LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }
}
