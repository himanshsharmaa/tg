package com.astr.uncle.domain.models

/**
 * Domain model for system log entries shown in the Logs screen.
 */
data class LogEntry(
    val id: Long,
    val timestamp: Long,
    val level: Level,
    val tag: String,
    val message: String,
    val throwable: String? = null,
) {
    enum class Level(val label: String) {
        VERBOSE("V"), DEBUG("D"), INFO("I"), WARNING("W"), ERROR("E");
    }
}
