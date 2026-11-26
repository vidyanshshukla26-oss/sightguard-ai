package com.example.core.diagnostics

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.example.domain.model.DiagnosticsSnapshot
import java.util.ArrayDeque

/**
 * Tracks real-time camera FPS, inference FPS, rolling latency, heap memory,
 * battery telemetry, connectivity, and thermal throttling status.
 */
class DeviceDiagnosticsMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val cameraTimestamps = ArrayDeque<Long>(64)
    private val inferenceTimestamps = ArrayDeque<Long>(64)
    private val latencySamplesMs = ArrayDeque<Long>(32)

    @Synchronized
    fun recordCameraFrame(nowMs: Long = System.currentTimeMillis()) {
        cameraTimestamps.addLast(nowMs)
        pruneWindow(cameraTimestamps, nowMs, 2000L)
    }

    @Synchronized
    fun recordInferenceCycle(latencyMs: Long, nowMs: Long = System.currentTimeMillis()) {
        inferenceTimestamps.addLast(nowMs)
        pruneWindow(inferenceTimestamps, nowMs, 2000L)
        latencySamplesMs.addLast(latencyMs.coerceAtLeast(0L))
        if (latencySamplesMs.size > 24) {
            latencySamplesMs.removeFirst()
        }
    }

    @Synchronized
    fun resetFpsCounters() {
        cameraTimestamps.clear()
        inferenceTimestamps.clear()
        latencySamplesMs.clear()
    }

    fun getThermalInfo(): Pair<Boolean, String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return false to "NOMINAL"
        }
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return false to "UNKNOWN"
        return when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> false to "NORMAL"
            PowerManager.THERMAL_STATUS_LIGHT -> false to "WARM"
            PowerManager.THERMAL_STATUS_MODERATE -> true to "MODERATE THROTTLE"
            PowerManager.THERMAL_STATUS_SEVERE -> true to "SEVERE THROTTLE"
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> true to "CRITICAL THERMAL"
            else -> false to "NORMAL"
        }
    }

    fun effectiveInferenceFps(configuredFps: Int): Int {
        val (throttled, _) = getThermalInfo()
        val battery = getBatteryStatus()
        return when {
            throttled -> minOf(configuredFps, 4)
            battery.first <= 15 && !battery.second -> minOf(configuredFps, 6)
            else -> configuredFps.coerceIn(2, 15)
        }
    }

    fun getBatteryStatus(): Pair<Int, Boolean> {
        val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 100
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    fun isNetworkOnline(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    @Synchronized
    fun snapshot(
        detectionBackend: String,
        customYoloModelStatus: String,
        depthBackendStatus: String,
        arCoreSupported: Boolean
    ): DiagnosticsSnapshot {
        val now = System.currentTimeMillis()
        pruneWindow(cameraTimestamps, now, 2000L)
        pruneWindow(inferenceTimestamps, now, 2000L)

        val camFps = cameraTimestamps.size / 2f
        val infFps = inferenceTimestamps.size / 2f
        val avgLat = if (latencySamplesMs.isEmpty()) 0L else latencySamplesMs.average().toLong()

        val runtime = Runtime.getRuntime()
        val usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        val maxMb = runtime.maxMemory() / (1024 * 1024)

        val (throttled, thermalLabel) = getThermalInfo()
        val (batteryPct, charging) = getBatteryStatus()

        return DiagnosticsSnapshot(
            cameraFps = camFps,
            inferenceFps = infFps,
            averageLatencyMs = avgLat,
            detectionBackend = detectionBackend,
            customYoloModelStatus = customYoloModelStatus,
            depthBackendStatus = depthBackendStatus,
            arCoreSupported = arCoreSupported,
            isThermalThrottled = throttled,
            thermalStatusLabel = thermalLabel,
            memoryUsedMb = usedMb,
            memoryMaxMb = maxMb,
            batteryPercent = batteryPct,
            isCharging = charging,
            isOnline = isNetworkOnline()
        )
    }

    private fun pruneWindow(deque: ArrayDeque<Long>, nowMs: Long, windowMs: Long) {
        while (deque.isNotEmpty() && nowMs - deque.first() > windowMs) {
            deque.removeFirst()
        }
    }
}
