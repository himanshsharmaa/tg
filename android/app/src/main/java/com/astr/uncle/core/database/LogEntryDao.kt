package com.astr.uncle.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.astr.uncle.data.local.entities.LogEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LogEntryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: LogEntryEntity)

    @Query("SELECT * FROM log_entries ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentFlow(limit: Int = 500): Flow<List<LogEntryEntity>>

    @Query("SELECT * FROM log_entries ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 500): List<LogEntryEntity>

    @Query("SELECT * FROM log_entries WHERE level = :level ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getByLevel(level: LogEntryEntity.LogLevel, limit: Int = 200): List<LogEntryEntity>

    @Query("SELECT COUNT(*) FROM log_entries")
    suspend fun getCount(): Int

    @Query("DELETE FROM log_entries WHERE timestamp < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long): Int

    @Query("DELETE FROM log_entries WHERE id NOT IN (SELECT id FROM log_entries ORDER BY timestamp DESC LIMIT :keepCount)")
    suspend fun keepOnlyRecent(keepCount: Int = 1000)

    @Query("DELETE FROM log_entries")
    suspend fun deleteAll()
}
