package com.astr.uncle.core.logging

import com.astr.uncle.core.database.LogEntryDao
import com.astr.uncle.data.local.entities.LogEntryEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Custom Timber tree that:
 * 1. Logs to Logcat (debug) or suppresses verbose logs (release)
 * 2. Persists ERROR and WARNING entries to the Room database for later export
 */
@Singleton
class UncleLogger @Inject constructor(
    private val logEntryDao: LogEntryDao,
) : Timber.Tree() {

    private val logScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        val level = when (priority) {
            android.util.Log.VERBOSE -> LogEntryEntity.LogLevel.VERBOSE
            android.util.Log.DEBUG -> LogEntryEntity.LogLevel.DEBUG
            android.util.Log.INFO -> LogEntryEntity.LogLevel.INFO
            android.util.Log.WARN -> LogEntryEntity.LogLevel.WARNING
            android.util.Log.ERROR -> LogEntryEntity.LogLevel.ERROR
            else -> LogEntryEntity.LogLevel.DEBUG
        }

        // Persist WARNING and ERROR to DB for diagnostics export
        if (level == LogEntryEntity.LogLevel.WARNING || level == LogEntryEntity.LogLevel.ERROR) {
            persistLog(level, tag ?: "Unknown", message, t)
        }
    }

    private fun persistLog(
        level: LogEntryEntity.LogLevel,
        tag: String,
        message: String,
        t: Throwable?,
    ) {
        logScope.launch {
            try {
                val entry = LogEntryEntity(
                    level = level,
                    tag = tag,
                    message = message,
                    throwable = t?.stackTraceToString()?.take(2000),
                )
                logEntryDao.insert(entry)
                // Keep only last 1000 entries
                logEntryDao.keepOnlyRecent(1000)
            } catch (e: Exception) {
                // Avoid recursive logging
                android.util.Log.e("UncleLogger", "Failed to persist log: ${e.message}")
            }
        }
    }
}
