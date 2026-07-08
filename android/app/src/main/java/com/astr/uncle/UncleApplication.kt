package com.astr.uncle

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.astr.uncle.core.logging.UncleLogger
import com.astr.uncle.services.sync.SyncService
import dagger.hilt.android.HiltAndroidApp
import timber.log.Timber
import javax.inject.Inject
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import okhttp3.OkHttpClient

@HiltAndroidApp
class UncleApplication : Application(), Configuration.Provider, SingletonImageLoader.Factory {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var uncleLogger: UncleLogger
    @Inject lateinit var syncService: SyncService
    @Inject lateinit var okHttpClient: OkHttpClient

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
            }
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        
        // Setup Timber
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
        Timber.plant(uncleLogger)

        Timber.i("UNCLE Application started. Starting background services.")
        
        // Start background tasks
        syncService.startPeriodicSync()
        syncService.startPeriodicCleanup()
    }
}
