package com.example.ai.depth

import com.example.domain.model.DepthMapFrame
import com.example.domain.model.DepthMeasurement
import com.example.domain.model.DepthSource
import com.example.domain.model.NormalizedBox

data class DepthAvailabilityStatus(
    val arCoreInstalledOrSupported: Boolean,
    val depthApiSupported: Boolean,
    val activeSource: DepthSource,
    val statusText: String
)

interface DepthEstimationEngine {
    suspend fun checkAvailability(): DepthAvailabilityStatus
    fun measureDepthForBox(box: NormalizedBox, depthFrame: DepthMapFrame?): DepthMeasurement
    fun updateLatestDepthFrame(frame: DepthMapFrame)
    fun clearLatestDepthFrame()
    fun latestDepthFrame(): DepthMapFrame?
    fun release()
}
