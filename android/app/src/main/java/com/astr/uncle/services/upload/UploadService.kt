package com.astr.uncle.services.upload

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.astr.uncle.R
import com.astr.uncle.core.camera.FrameAnalyzer
import com.astr.uncle.core.logging.PerformanceMonitor
import com.astr.uncle.core.network.NetworkMonitor
import com.astr.uncle.core.utils.Constants
import com.astr.uncle.domain.usecases.BufferFrameOfflineUseCase
import com.astr.uncle.domain.usecases.CaptureAndUploadFrameUseCase
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

import com.astr.uncle.core.websocket.WebSocketManager
import com.astr.uncle.domain.repository.EvidenceRepository
import java.util.concurrent.ConcurrentHashMap

/**
 * Foreground service that listens to the camera FrameAnalyzer and uploads/buffers frames.
 */
@AndroidEntryPoint
class UploadService : Service() {

    @Inject lateinit var frameAnalyzer: FrameAnalyzer
    @Inject lateinit var captureAndUploadUseCase: CaptureAndUploadFrameUseCase
    @Inject lateinit var bufferFrameUseCase: BufferFrameOfflineUseCase
    @Inject lateinit var networkMonitor: NetworkMonitor
    @Inject lateinit var performanceMonitor: PerformanceMonitor
    @Inject lateinit var webSocketManager: WebSocketManager
    @Inject lateinit var evidenceRepository: EvidenceRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var isOnline = true
    private val savedViolationTracks = ConcurrentHashMap.newKeySet<Int>()
    private val sentFramesCache = ConcurrentHashMap<String, ByteArray>()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(Constants.NOTIFICATION_ID_UPLOAD, createNotification())
        
        // Monitor network state
        networkMonitor.isOnline.onEach { online ->
            isOnline = online
            Timber.i("UploadService: Network state changed, online=$online")
        }.launchIn(serviceScope)

        // Process frames
        frameAnalyzer.frameFlow.onEach { payload ->
            performanceMonitor.onCameraFrame()
            
            if (isOnline) {
                // Cache frame bytes for matching websocket responses
                sentFramesCache[payload.frameId] = payload.imageBytes
                if (sentFramesCache.size > 50) {
                    sentFramesCache.keys.firstOrNull()?.let { sentFramesCache.remove(it) }
                }

                // Upload
                val result = captureAndUploadUseCase(payload)
                if (result.isSuccess) {
                    performanceMonitor.onUploadFrame()
                } else {
                    sentFramesCache.remove(payload.frameId)
                    // Fallback to buffer if upload fails
                    bufferFrameUseCase(payload)
                }
            } else {
                // Buffer offline
                bufferFrameUseCase(payload)
            }
        }.launchIn(serviceScope)

        // Listen to WebSocket detection results to save violations as local evidence (One Rider = One Evidence)
        webSocketManager.detectionResults.onEach { result ->
            if (result.hasViolation) {
                val trackId = result.trackId ?: result.primaryBoundingBox?.trackId
                if (trackId != null && savedViolationTracks.contains(trackId)) {
                    // Skip duplicate evidence saving for an already recorded rider track ID
                    result.frameId?.let { sentFramesCache.remove(it) }
                    return@onEach
                }
                val frameId = result.frameId
                if (frameId != null) {
                    val imageBytes = sentFramesCache.remove(frameId)
                    if (imageBytes != null) {
                        evidenceRepository.saveEvidence(result, imageBytes)
                        if (trackId != null) {
                            savedViolationTracks.add(trackId)
                            if (savedViolationTracks.size > 100) {
                                savedViolationTracks.clear()
                            }
                        }
                        Timber.i("UploadService: Saved single evidence for rider track=$trackId (frame=$frameId)")
                    } else {
                        Timber.w("UploadService: Received violation but image bytes not found in cache for frame=$frameId")
                    }
                }
            } else {
                // Clean up non-violation frames from cache
                result.frameId?.let { sentFramesCache.remove(it) }
            }
        }.launchIn(serviceScope)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            Constants.NOTIFICATION_CHANNEL_UPLOAD,
            getString(R.string.notification_channel_upload),
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, Constants.NOTIFICATION_CHANNEL_UPLOAD)
            .setContentTitle(getString(R.string.notification_upload_title))
            .setContentText(getString(R.string.notification_upload_text))
            .setSmallIcon(R.drawable.ic_uncle_logo)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
