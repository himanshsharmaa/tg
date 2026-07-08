package com.astr.uncle.core.logging

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Debug
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real-time performance metrics collection.
 * Tracks camera FPS, upload FPS, queue size, memory, CPU usage, battery.
 */
@Singleton
class PerformanceMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    data class PerformanceStats(
        val cameraFps: Float = 0f,
        val uploadFps: Float = 0f,
        val queueSize: Int = 0,
        val heapUsedMb: Float = 0f,
        val heapMaxMb: Float = 0f,
        val nativeHeapMb: Float = 0f,
        val batteryPercent: Int = 0,
        val isCharging: Boolean = false,
        val wsLatencyMs: Long = 0L,
        val serverResponseTimeMs: Long = 0L,
        val gpsAccuracyM: Float = 0f,
        val networkBandwidthKbps: Int = 0,
    )

    private val _stats = MutableStateFlow(PerformanceStats())
    val stats: StateFlow<PerformanceStats> = _stats

    // FPS counters
    private var cameraFrameCount = 0L
    private var uploadFrameCount = 0L
    private var lastFpsComputeMs = System.currentTimeMillis()

    private val activityManager =
        context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

    fun onCameraFrame() { cameraFrameCount++ }
    fun onUploadFrame() { uploadFrameCount++ }

    fun updateQueueSize(size: Int) {
        _stats.value = _stats.value.copy(queueSize = size)
    }

    fun updateWsLatency(latencyMs: Long) {
        _stats.value = _stats.value.copy(wsLatencyMs = latencyMs)
    }

    fun updateGpsAccuracy(accuracyM: Float) {
        _stats.value = _stats.value.copy(gpsAccuracyM = accuracyM)
    }

    fun updateNetworkBandwidth(kbps: Int) {
        _stats.value = _stats.value.copy(networkBandwidthKbps = kbps)
    }

    /**
     * Call this periodically (e.g., every second) to compute FPS and memory.
     */
    fun tick() {
        val now = System.currentTimeMillis()
        val elapsed = (now - lastFpsComputeMs).coerceAtLeast(1)
        val elapsedSec = elapsed / 1000f

        val cameraFps = cameraFrameCount / elapsedSec
        val uploadFps = uploadFrameCount / elapsedSec

        cameraFrameCount = 0
        uploadFrameCount = 0
        lastFpsComputeMs = now

        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        val heapUsed = Debug.getNativeHeapAllocatedSize()
        val heapMax = Runtime.getRuntime().maxMemory()
        val nativeHeap = Debug.getNativeHeapSize()

        val batteryIntent = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val batteryLevel = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
        val batteryScale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPercent = (batteryLevel * 100 / batteryScale)
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val isCharging = plugged != 0

        _stats.value = _stats.value.copy(
            cameraFps = cameraFps,
            uploadFps = uploadFps,
            heapUsedMb = heapUsed / (1024f * 1024f),
            heapMaxMb = heapMax / (1024f * 1024f),
            nativeHeapMb = nativeHeap / (1024f * 1024f),
            batteryPercent = batteryPercent,
            isCharging = isCharging,
        )
    }
}
