package com.astr.uncle.data.repository

import com.astr.uncle.core.database.BufferedFrameDao
import com.astr.uncle.core.storage.FrameFileStore
import com.astr.uncle.data.local.entities.BufferedFrameEntity
import com.astr.uncle.domain.models.FramePayload
import com.astr.uncle.domain.models.SyncStatus
import com.astr.uncle.domain.repository.BufferRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BufferRepositoryImpl @Inject constructor(
    private val bufferedFrameDao: BufferedFrameDao,
    private val frameFileStore: FrameFileStore
) : BufferRepository {

    @Volatile
    private var currentUploadSpeed = 0L

    override suspend fun bufferFrame(payload: FramePayload): Result<Unit> {
        return try {
            val filePath = frameFileStore.saveFrame(payload.frameId, payload.imageBytes)
            if (filePath != null) {
                val entity = BufferedFrameEntity(
                    id = payload.frameId,
                    deviceId = payload.deviceId,
                    timestamp = payload.timestamp,
                    filePath = filePath,
                    latitude = payload.gpsData?.latitude ?: 0.0,
                    longitude = payload.gpsData?.longitude ?: 0.0,
                    accuracy = payload.gpsData?.accuracy ?: 0f,
                    speed = payload.gpsData?.speed ?: 0f,
                    heading = payload.gpsData?.heading ?: 0f,
                    width = payload.width,
                    height = payload.height,
                    jpegQuality = payload.jpegQuality,
                    fileSizeBytes = payload.imageBytes.size.toLong()
                )
                bufferedFrameDao.insert(entity)
                Result.success(Unit)
            } else {
                Result.failure(Exception("Failed to save frame to disk"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getPendingFrames(limit: Int): List<BufferedFrameEntity> {
        return bufferedFrameDao.getOldestPendingFrames(limit)
    }

    override fun getPendingCountFlow(): Flow<Int> {
        return bufferedFrameDao.getPendingCountFlow()
    }

    override suspend fun markUploaded(frameId: String) {
        bufferedFrameDao.updateStatus(frameId, BufferedFrameEntity.UploadStatus.UPLOADED, System.currentTimeMillis())
    }

    override suspend fun markFailed(frameId: String, error: String?) {
        bufferedFrameDao.markFailed(frameId, error)
    }

    override suspend fun deleteUploaded() {
        bufferedFrameDao.deleteUploaded()
    }

    override fun getSyncStatusFlow(): Flow<SyncStatus> {
        return bufferedFrameDao.getPendingCountFlow().map { pendingCount ->
            val uploadedCount = bufferedFrameDao.getUploadedCount()
            val failedCount = bufferedFrameDao.getFailedCount()
            val totalBytes = bufferedFrameDao.getTotalSizeBytes() ?: 0L
            
            // If not syncing, force speed to 0
            val speed = if (pendingCount > 0) currentUploadSpeed else 0L
            
            SyncStatus(
                pendingFrames = pendingCount,
                uploadedFrames = uploadedCount,
                failedFrames = failedCount,
                totalStorageBytes = totalBytes,
                uploadSpeedBytesPerSec = speed,
                estimatedSyncSeconds = if (pendingCount > 0 && speed > 0L) (totalBytes / speed) else if (pendingCount > 0) (pendingCount / 5L) else 0L,
                isSyncing = pendingCount > 0
            )
        }
    }

    override suspend fun clearAll() {
        bufferedFrameDao.deleteAll()
        frameFileStore.clearAllFrames()
    }

    override fun updateUploadSpeed(bytesPerSec: Long) {
        currentUploadSpeed = bytesPerSec
    }
}
