package com.astr.uncle.data.local.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity for offline-buffered frame metadata.
 * Image bytes are stored on disk; only the file path is stored here.
 */
@Entity(
    tableName = "buffered_frames",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["uploadStatus"]),
    ]
)
data class BufferedFrameEntity(
    @PrimaryKey
    val id: String,                     // UUID frame ID

    val deviceId: String,
    val timestamp: Long,
    val filePath: String,               // Absolute path to JPEG on disk

    // GPS metadata
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
    val speed: Float,
    val heading: Float,

    // Frame metadata
    val width: Int,
    val height: Int,
    val jpegQuality: Int,
    val fileSizeBytes: Long,

    val uploadStatus: UploadStatus = UploadStatus.PENDING,
    val retryCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val uploadedAt: Long? = null,
    val errorMessage: String? = null,
) {
    enum class UploadStatus {
        PENDING,
        UPLOADING,
        UPLOADED,
        FAILED,
    }
}
