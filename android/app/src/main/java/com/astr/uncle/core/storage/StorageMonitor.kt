package com.astr.uncle.core.storage

import com.astr.uncle.core.database.BufferedFrameDao
import com.astr.uncle.core.utils.Constants
import com.astr.uncle.core.utils.toMb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Continuously monitors offline buffer storage usage.
 *
 * When usage exceeds [Constants.PRUNE_THRESHOLD_BYTES] (180 MB):
 * → Deletes oldest frames until below threshold
 * → Preserves newest frames
 * → Never crashes, never interrupts camera
 *
 * Circular buffer implementation: FIFO eviction.
 */
@Singleton
class StorageMonitor @Inject constructor(
    private val frameFileStore: FrameFileStore,
    private val bufferedFrameDao: BufferedFrameDao,
) {
    private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null

    data class StorageStats(
        val usedBytes: Long,
        val usedMb: Float,
        val usagePercent: Float,
        val isNearLimit: Boolean,
        val totalFramesOnDisk: Int,
    )

    private val _storageStats = MutableStateFlow(
        StorageStats(0L, 0f, 0f, false, 0)
    )
    val storageStats: StateFlow<StorageStats> = _storageStats

    fun startMonitoring() {
        monitorJob?.cancel()
        monitorJob = monitorScope.launch {
            while (isActive) {
                try {
                    checkAndPruneIfNeeded()
                } catch (e: Exception) {
                    Timber.e(e, "StorageMonitor: Error during check")
                }
                delay(5_000L) // Check every 5 seconds
            }
        }
        Timber.i("StorageMonitor: Started")
    }

    fun stopMonitoring() {
        monitorJob?.cancel()
        Timber.i("StorageMonitor: Stopped")
    }

    private suspend fun checkAndPruneIfNeeded() {
        val usedBytes = frameFileStore.getFramesDirSizeBytes()
        val usedMb = usedBytes.toMb()
        val usagePercent = (usedBytes.toFloat() / Constants.MAX_BUFFER_BYTES.toFloat()) * 100f

        _storageStats.value = StorageStats(
            usedBytes = usedBytes,
            usedMb = usedMb,
            usagePercent = usagePercent,
            isNearLimit = usedBytes >= Constants.PRUNE_THRESHOLD_BYTES,
            totalFramesOnDisk = frameFileStore.getAllFrameFiles().size,
        )

        if (usedBytes >= Constants.PRUNE_THRESHOLD_BYTES) {
            pruneOldestFrames(usedBytes)
        }
    }

    /**
     * Deletes oldest frames until storage drops below [Constants.PRUNE_THRESHOLD_BYTES].
     * Operates in batches of 20 for efficiency.
     */
    private suspend fun pruneOldestFrames(currentUsedBytes: Long) {
        Timber.w("StorageMonitor: Storage at ${currentUsedBytes.toMb()}MB — pruning oldest frames")
        var pruned = 0
        var totalUsed = currentUsedBytes

        while (totalUsed >= Constants.PRUNE_THRESHOLD_BYTES) {
            // Get oldest file paths from DB
            val oldestFrames = bufferedFrameDao.getOldestPendingFrames(20)
            if (oldestFrames.isEmpty()) {
                Timber.w("StorageMonitor: No more frames to prune but still over limit")
                break
            }

            oldestFrames.forEach { frame ->
                frameFileStore.deleteFrame(frame.filePath)
                bufferedFrameDao.deleteById(frame.id)
                pruned++
            }

            totalUsed = frameFileStore.getFramesDirSizeBytes()
        }

        Timber.i("StorageMonitor: Pruned $pruned frames. New size: ${totalUsed.toMb()}MB")
    }
}
