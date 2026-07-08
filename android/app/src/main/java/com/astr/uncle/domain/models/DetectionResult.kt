package com.astr.uncle.domain.models

import com.google.gson.annotations.SerializedName

/**
 * Server detection response deserialized from WebSocket JSON.
 * Must exactly match the server's DetectionResponse Pydantic schema.
 */
data class DetectionResult(
    @SerializedName("track_id")
    val trackId: Int? = null,

    @SerializedName("frame_id")
    val frameId: String? = null,

    @SerializedName("device_id")
    val deviceId: String? = null,

    @SerializedName("timestamp")
    val timestamp: Long? = null,

    @SerializedName("helmet")
    val helmetDetected: Boolean = true,

    @SerializedName("plate_number")
    val plateNumber: String? = null,

    @SerializedName("confidence")
    val confidence: Float = 0f,

    @SerializedName("violation")
    val violationLabel: String? = null,

    @SerializedName("violation_type")
    val violationType: String? = null,

    /** List of all detected bounding boxes returned by the server */
    @SerializedName("bounding_boxes")
    val boundingBoxes: List<BoundingBox> = emptyList(),

    @SerializedName("vehicle_class")
    val vehicleClass: String? = null,

    @SerializedName("speed_kmh")
    val speedKmh: Float? = null,

    @SerializedName("is_violation_event")
    val isViolationEvent: Boolean = false,
) {
    val hasViolation: Boolean
        get() = isViolationEvent || (!violationType.isNullOrBlank() && isViolationEvent)

    val displayLabel: String
        get() = violationLabel ?: if (!helmetDetected) "NO HELMET" else ""

    /** Convenience accessor: returns the first bounding box if present */
    val primaryBoundingBox: BoundingBox?
        get() = boundingBoxes.firstOrNull()
}

/**
 * Bounding box as returned by the server (normalized 0.0–1.0, [x_min, y_min, x_max, y_max]).
 * Matches the server's BoundingBox Pydantic model.
 */
data class BoundingBox(
    @SerializedName("x_min") val xMin: Float = 0f,
    @SerializedName("y_min") val yMin: Float = 0f,
    @SerializedName("x_max") val xMax: Float = 0f,
    @SerializedName("y_max") val yMax: Float = 0f,
    @SerializedName("confidence") val confidence: Float = 0f,
    @SerializedName("class_name") val className: String = "",
    @SerializedName("track_id") val trackId: Int? = null,
) {
    val width: Float get() = xMax - xMin
    val height: Float get() = yMax - yMin
    val isValid: Boolean get() = width > 0 && height > 0
}
