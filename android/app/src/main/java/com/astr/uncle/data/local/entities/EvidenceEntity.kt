package com.astr.uncle.data.local.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity for captured evidence records.
 */
@Entity(
    tableName = "evidence",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["violationType"]),
        Index(value = ["plateNumber"]),
    ]
)
data class EvidenceEntity(
    @PrimaryKey
    val id: String,                     // UUID

    val frameId: String,
    val deviceId: String,
    val timestamp: Long,

    // Detection data
    val violationType: String,
    val violationLabel: String,
    val plateNumber: String?,
    val trackId: String?,
    val confidence: Float,
    val helmetDetected: Boolean,
    val riderCount: Int,

    // Bounding box
    val boxLeft: Float = 0f,
    val boxTop: Float = 0f,
    val boxRight: Float = 0f,
    val boxBottom: Float = 0f,

    val plateBoxLeft: Float = 0f,
    val plateBoxTop: Float = 0f,
    val plateBoxRight: Float = 0f,
    val plateBoxBottom: Float = 0f,

    // GPS
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,

    // Image paths
    val originalImagePath: String,
    val annotatedImagePath: String?,

    val isSynced: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val notes: String? = null,
)
