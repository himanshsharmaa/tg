package com.astr.uncle.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.astr.uncle.data.local.entities.BufferedFrameEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BufferedFrameDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(frame: BufferedFrameEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(frames: List<BufferedFrameEntity>)

    @Update
    suspend fun update(frame: BufferedFrameEntity)

    @Query("SELECT * FROM buffered_frames WHERE uploadStatus = 'PENDING' ORDER BY timestamp ASC LIMIT :limit")
    suspend fun getOldestPendingFrames(limit: Int): List<BufferedFrameEntity>

    @Query("SELECT * FROM buffered_frames WHERE uploadStatus = 'PENDING' ORDER BY timestamp ASC LIMIT :limit")
    fun getPendingFramesFlow(limit: Int = 100): Flow<List<BufferedFrameEntity>>

    @Query("SELECT COUNT(*) FROM buffered_frames WHERE uploadStatus = 'PENDING'")
    fun getPendingCountFlow(): Flow<Int>

    @Query("SELECT COUNT(*) FROM buffered_frames WHERE uploadStatus = 'PENDING'")
    suspend fun getPendingCount(): Int

    @Query("SELECT COUNT(*) FROM buffered_frames WHERE uploadStatus = 'UPLOADED'")
    suspend fun getUploadedCount(): Int

    @Query("SELECT COUNT(*) FROM buffered_frames WHERE uploadStatus = 'FAILED'")
    suspend fun getFailedCount(): Int

    @Query("SELECT SUM(fileSizeBytes) FROM buffered_frames")
    suspend fun getTotalSizeBytes(): Long?

    @Query("UPDATE buffered_frames SET uploadStatus = :status, uploadedAt = :uploadedAt WHERE id = :frameId")
    suspend fun updateStatus(
        frameId: String,
        status: BufferedFrameEntity.UploadStatus,
        uploadedAt: Long? = null,
    )

    @Query("UPDATE buffered_frames SET uploadStatus = 'PENDING', retryCount = retryCount + 1, errorMessage = :error WHERE id = :frameId")
    suspend fun markFailed(frameId: String, error: String?)

    @Query("DELETE FROM buffered_frames WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM buffered_frames WHERE uploadStatus = 'UPLOADED'")
    suspend fun deleteUploaded(): Int

    @Query("DELETE FROM buffered_frames WHERE timestamp < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long): Int

    @Query("SELECT * FROM buffered_frames ORDER BY timestamp DESC")
    fun getAllFlow(): Flow<List<BufferedFrameEntity>>

    @Query("SELECT * FROM buffered_frames")
    suspend fun getAll(): List<BufferedFrameEntity>

    @Query("DELETE FROM buffered_frames")
    suspend fun deleteAll()
}
