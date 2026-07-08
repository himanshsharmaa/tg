package com.astr.uncle.domain.repository

import com.astr.uncle.data.local.entities.BufferedFrameEntity
import com.astr.uncle.domain.models.FramePayload
import com.astr.uncle.domain.models.SyncStatus
import kotlinx.coroutines.flow.Flow

interface BufferRepository {
    suspend fun bufferFrame(payload: FramePayload): Result<Unit>
    suspend fun getPendingFrames(limit: Int = 10): List<BufferedFrameEntity>
    fun getPendingCountFlow(): Flow<Int>
    suspend fun markUploaded(frameId: String)
    suspend fun markFailed(frameId: String, error: String?)
    suspend fun deleteUploaded()
    fun getSyncStatusFlow(): Flow<SyncStatus>
    suspend fun clearAll()
    fun updateUploadSpeed(bytesPerSec: Long)
}
