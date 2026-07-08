package com.astr.uncle.core.gps

/**
 * Domain model for GPS location data attached to every camera frame.
 */
data class GpsData(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,        // metres
    val speed: Float,           // m/s
    val heading: Float,         // degrees (0–360)
    val altitude: Double,       // metres
    val timestamp: Long,        // epoch millis
    val provider: String = "fused",
) {
    val isValid: Boolean get() = accuracy > 0 && latitude != 0.0 && longitude != 0.0

    val speedKmh: Float get() = speed * 3.6f

    companion object {
        fun empty() = GpsData(
            latitude = 0.0,
            longitude = 0.0,
            accuracy = 0f,
            speed = 0f,
            heading = 0f,
            altitude = 0.0,
            timestamp = System.currentTimeMillis(),
        )
    }
}
