package com.astr.uncle.domain.models

import com.astr.uncle.core.gps.GpsData

/**
 * Domain model for a captured evidence record.
 */
data class Evidence(
    val id: String,
    val frameId: String,
    val deviceId: String,
    val timestamp: Long,

    // Detection
    val violationType: ViolationType,
    val violationLabel: String,
    val plateNumber: String?,
    val trackId: String?,
    val confidence: Float,
    val helmetDetected: Boolean,
    val riderCount: Int,

    // Bounding box (normalized 0.0–1.0)
    val boxLeft: Float,
    val boxTop: Float,
    val boxRight: Float,
    val boxBottom: Float,

    val plateBoxLeft: Float,
    val plateBoxTop: Float,
    val plateBoxRight: Float,
    val plateBoxBottom: Float,

    // Location
    val gpsData: GpsData,

    // File paths
    val originalImagePath: String,
    val annotatedImagePath: String?,

    val isSynced: Boolean,
    val createdAt: Long,
    val notes: String?,
)
