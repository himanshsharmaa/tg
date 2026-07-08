package com.astr.uncle.domain.models

/**
 * Represents sync status for the sync screen.
 */
data class SyncStatus(
    val pendingFrames: Int = 0,
    val uploadedFrames: Int = 0,
    val failedFrames: Int = 0,
    val totalStorageBytes: Long = 0L,
    val uploadSpeedBytesPerSec: Long = 0L,
    val estimatedSyncSeconds: Long = 0L,
    val isSyncing: Boolean = false,
    val lastSyncMs: Long = 0L,
) {
    val progressPercent: Float
        get() {
            val total = pendingFrames + uploadedFrames
            return if (total == 0) 1f else uploadedFrames.toFloat() / total.toFloat()
        }
}
