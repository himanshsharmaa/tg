package com.astr.uncle.core.camera

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Token-bucket rate limiter for frame sampling.
 *
 * Ensures frames are emitted at the correct FPS regardless of the
 * source (camera) frame rate. Thread-safe via Mutex.
 *
 * Online:  5 FPS
 * Offline: 2 FPS
 */
@Singleton
class FrameSampler @Inject constructor() {

    private val mutex = Mutex()

    // State
    private var targetFps: Int = 2
    private var lastEmitTimeMs: Long = 0L
    private var frameDropCount: Long = 0L
    private var frameEmitCount: Long = 0L

    // Computed interval between accepted frames
    private val intervalMs: Long get() = (1000L / targetFps.coerceAtLeast(1))

    /**
     * Update sampling rate. Call when network state changes.
     */
    suspend fun setTargetFps(fps: Int) = mutex.withLock {
        Timber.d("FrameSampler: FPS updated $targetFps → $fps")
        targetFps = fps.coerceIn(1, 30)
        lastEmitTimeMs = 0L // reset to allow immediate first frame
    }

    /**
     * Returns true if this frame should be forwarded for processing.
     * Returns false (drops the frame) if not enough time has elapsed
     * since the last accepted frame.
     */
    suspend fun shouldAccept(): Boolean = mutex.withLock {
        val now = System.currentTimeMillis()
        return@withLock if (now - lastEmitTimeMs >= intervalMs) {
            lastEmitTimeMs = now
            frameEmitCount++
            true
        } else {
            frameDropCount++
            false
        }
    }

    /** Reset counters (e.g., when monitoring stops) */
    suspend fun reset() = mutex.withLock {
        lastEmitTimeMs = 0L
        frameDropCount = 0L
        frameEmitCount = 0L
    }

    suspend fun getStats(): SamplerStats = mutex.withLock {
        SamplerStats(targetFps, frameEmitCount, frameDropCount)
    }

    data class SamplerStats(
        val targetFps: Int,
        val emittedFrames: Long,
        val droppedFrames: Long,
    )
}
