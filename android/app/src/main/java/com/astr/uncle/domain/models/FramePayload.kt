package com.astr.uncle.domain.models

import com.astr.uncle.core.gps.GpsData

/**
 * Represents a single camera frame ready for upload or buffering.
 */
data class FramePayload(
    val frameId: String,
    val deviceId: String,
    val timestamp: Long,
    val gpsData: GpsData?,
    val imageBytes: ByteArray,
    val width: Int,
    val height: Int,
    val jpegQuality: Int,
    val isOfflineBuffer: Boolean = false,
) {
    val sizeBytes: Int get() = imageBytes.size

    // Exclude imageBytes from equals/hashCode for performance
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as FramePayload
        return frameId == other.frameId
    }

    override fun hashCode(): Int = frameId.hashCode()
}
