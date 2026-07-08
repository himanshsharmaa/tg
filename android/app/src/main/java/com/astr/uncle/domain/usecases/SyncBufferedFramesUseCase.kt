package com.astr.uncle.domain.usecases

import com.astr.uncle.core.storage.FrameFileStore
import com.astr.uncle.domain.models.FramePayload
import com.astr.uncle.domain.repository.BufferRepository
import com.astr.uncle.domain.repository.FrameUploadRepository
import kotlinx.coroutines.delay
import timber.log.Timber
import javax.inject.Inject

class SyncBufferedFramesUseCase @Inject constructor(
    private val bufferRepository: BufferRepository,
    private val frameUploadRepository: FrameUploadRepository,
    private val frameFileStore: FrameFileStore,
) {
    suspend operator fun invoke(): Result<Int> {
        var syncedCount = 0
        try {
            while (true) {
                // Batch size of 10
                val pendingFrames = bufferRepository.getPendingFrames(10)
                if (pendingFrames.isEmpty()) break

                for (frameEntity in pendingFrames) {
                    val imageBytes = frameFileStore.readFrame(frameEntity.filePath)
                    if (imageBytes == null) {
                        Timber.w("SyncBufferedFramesUseCase: Image missing for frame ${frameEntity.id}, marking failed")
                        bufferRepository.markFailed(frameEntity.id, "Image file missing")
                        continue
                    }

                    // Create GPS data if valid
                    val gpsData = if (frameEntity.latitude != 0.0 && frameEntity.longitude != 0.0) {
                        com.astr.uncle.core.gps.GpsData(
                            latitude = frameEntity.latitude,
                            longitude = frameEntity.longitude,
                            accuracy = frameEntity.accuracy,
                            speed = frameEntity.speed,
                            heading = frameEntity.heading,
                            altitude = 0.0,
                            timestamp = frameEntity.timestamp,
                        )
                    } else null

                    val payload = FramePayload(
                        frameId = frameEntity.id,
                        deviceId = frameEntity.deviceId,
                        timestamp = frameEntity.timestamp,
                        gpsData = gpsData,
                        imageBytes = imageBytes,
                        width = frameEntity.width,
                        height = frameEntity.height,
                        jpegQuality = frameEntity.jpegQuality,
                        isOfflineBuffer = true, // marks it as a buffered frame
                    )

                    // Upload via HTTP (more reliable for batch sync than WS)
                    val startTime = System.currentTimeMillis()
                    val result = frameUploadRepository.uploadFrameHttp(payload)
                    val durationMs = System.currentTimeMillis() - startTime
                    
                    if (result.isSuccess) {
                        bufferRepository.markUploaded(frameEntity.id)
                        frameFileStore.deleteFrame(frameEntity.filePath)
                        syncedCount++
                        
                        // Calculate upload speed
                        val sizeInBytes = imageBytes.size
                        if (durationMs > 0) {
                            val speedBps = (sizeInBytes.toLong() * 1000L) / durationMs
                            bufferRepository.updateUploadSpeed(speedBps)
                        }
                    } else {
                        bufferRepository.markFailed(frameEntity.id, result.exceptionOrNull()?.message)
                        // If one fails, network might be down again, stop syncing
                        bufferRepository.updateUploadSpeed(0L)
                        return Result.success(syncedCount)
                    }
                    
                    delay(100) // Small delay between uploads
                }
            }
            
            // Cleanup database
            bufferRepository.deleteUploaded()
            bufferRepository.updateUploadSpeed(0L)
            
            return Result.success(syncedCount)
        } catch (e: Exception) {
            Timber.e(e, "SyncBufferedFramesUseCase: Sync failed")
            bufferRepository.updateUploadSpeed(0L)
            return Result.failure(e)
        }
    }
}
