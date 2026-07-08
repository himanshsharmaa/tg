package com.astr.uncle.data.local.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity for system log entries.
 */
@Entity(
    tableName = "log_entries",
    indices = [Index(value = ["timestamp"]), Index(value = ["level"])]
)
data class LogEntryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val timestamp: Long = System.currentTimeMillis(),
    val level: LogLevel,
    val tag: String,
    val message: String,
    val throwable: String? = null,  // Serialized stack trace

    // Performance metrics at time of log
    val cameraFps: Float? = null,
    val uploadFps: Float? = null,
    val queueSize: Int? = null,
    val memoryMb: Float? = null,
    val batteryPercent: Int? = null,
) {
    enum class LogLevel {
        VERBOSE, DEBUG, INFO, WARNING, ERROR
    }
}
