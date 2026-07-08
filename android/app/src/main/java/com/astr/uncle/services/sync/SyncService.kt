package com.astr.uncle.services.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.astr.uncle.core.utils.Constants
import com.astr.uncle.core.worker.CleanupWorker
import com.astr.uncle.core.worker.SyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Helper class to schedule WorkManager background tasks for sync and cleanup.
 */
@Singleton
class SyncService @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val workManager = WorkManager.getInstance(context)

    fun startPeriodicSync() {
        val syncConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        // Sync every 15 minutes (minimum allowed by WorkManager)
        val syncRequest = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(syncConstraints)
            .addTag(Constants.WORK_TAG_SYNC)
            .build()

        workManager.enqueueUniquePeriodicWork(
            Constants.WORK_NAME_SYNC,
            ExistingPeriodicWorkPolicy.KEEP,
            syncRequest
        )
        
        Timber.i("SyncService: Scheduled periodic sync worker")
    }

    fun startPeriodicCleanup() {
        // Cleanup every 1 hour
        val cleanupRequest = PeriodicWorkRequestBuilder<CleanupWorker>(1, TimeUnit.HOURS)
            .addTag(Constants.WORK_TAG_CLEANUP)
            .build()

        workManager.enqueueUniquePeriodicWork(
            Constants.WORK_NAME_CLEANUP,
            ExistingPeriodicWorkPolicy.KEEP,
            cleanupRequest
        )
        
        Timber.i("SyncService: Scheduled periodic cleanup worker")
    }

    fun stopPeriodicSync() {
        workManager.cancelUniqueWork(Constants.WORK_NAME_SYNC)
        Timber.i("SyncService: Cancelled periodic sync worker")
    }

    fun stopPeriodicCleanup() {
        workManager.cancelUniqueWork(Constants.WORK_NAME_CLEANUP)
        Timber.i("SyncService: Cancelled periodic cleanup worker")
    }
}
