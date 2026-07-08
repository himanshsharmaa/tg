package com.astr.uncle.core.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.astr.uncle.domain.usecases.SyncBufferedFramesUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import timber.log.Timber

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val syncBufferedFramesUseCase: SyncBufferedFramesUseCase
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        Timber.i("SyncWorker: Starting background sync")
        
        val result = syncBufferedFramesUseCase()
        
        return if (result.isSuccess) {
            val count = result.getOrDefault(0)
            Timber.i("SyncWorker: Sync complete. Uploaded $count frames.")
            Result.success()
        } else {
            Timber.e(result.exceptionOrNull(), "SyncWorker: Sync failed")
            Result.retry()
        }
    }
}
