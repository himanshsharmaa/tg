package com.astr.uncle.core.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.astr.uncle.core.database.BufferedFrameDao
import com.astr.uncle.core.database.LogEntryDao
import com.astr.uncle.core.storage.FrameFileStore
import com.astr.uncle.core.utils.Constants
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import timber.log.Timber

@HiltWorker
class CleanupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val bufferedFrameDao: BufferedFrameDao,
    private val logEntryDao: LogEntryDao,
    private val frameFileStore: FrameFileStore
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        Timber.i("CleanupWorker: Starting periodic cleanup")
        
        try {
            // 1. Delete frames older than 10 minutes
            val cutoffMs = System.currentTimeMillis() - (Constants.MAX_OFFLINE_DURATION_MINUTES * 60 * 1000)
            val deletedFrames = bufferedFrameDao.deleteOlderThan(cutoffMs)
            
            // 2. Keep only last 1000 logs
            logEntryDao.keepOnlyRecent(1000)
            
            // 3. Cleanup orphaned files on disk
            val validFramePaths = bufferedFrameDao.getAll().map { it.filePath }
            var orphanedFilesDeleted = 0
            
            frameFileStore.getAllFrameFiles().forEach { file ->
                if (!validFramePaths.contains(file.absolutePath)) {
                    if (file.delete()) orphanedFilesDeleted++
                }
            }
            
            Timber.i("CleanupWorker: Deleted $deletedFrames old DB frames, $orphanedFilesDeleted orphaned files.")
            return Result.success()
        } catch (e: Exception) {
            Timber.e(e, "CleanupWorker: Failed")
            return Result.failure()
        }
    }
}
