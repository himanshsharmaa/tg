package com.astr.uncle.core.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.astr.uncle.core.gps.GpsData
import com.astr.uncle.core.gps.GpsManager
import com.astr.uncle.core.utils.generateFrameId
import com.astr.uncle.domain.models.FramePayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * CameraX ImageAnalysis.Analyzer implementation.
 *
 * Receives every camera frame, applies the FrameSampler rate limiter,
 * converts YUV → JPEG, attaches GPS metadata, and emits a [FramePayload]
 * via a SharedFlow for downstream consumers (upload or local buffer).
 *
 * Never blocks the camera thread — all heavy work runs on Dispatchers.Default.
 */
@Singleton
class FrameAnalyzer @Inject constructor(
    private val frameSampler: FrameSampler,
    private val gpsManager: GpsManager,
) : ImageAnalysis.Analyzer {

    private val analyzerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _frameFlow = MutableSharedFlow<FramePayload>(
        replay = 0,
        extraBufferCapacity = 10,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val frameFlow: SharedFlow<FramePayload> = _frameFlow

    /** Current config — update via [updateConfig] when online/offline changes */
    @Volatile
    private var config: CameraConfig = CameraConfig.highQuality()

    /** Device ID injected after Hilt setup */
    var deviceId: String = "unknown"

    fun updateConfig(newConfig: CameraConfig) {
        config = newConfig
        analyzerScope.launch {
            frameSampler.setTargetFps(newConfig.uploadFps)
        }
    }

    @androidx.camera.core.ExperimentalGetImage
    override fun analyze(image: ImageProxy) {
        analyzerScope.launch {
            try {
                if (!frameSampler.shouldAccept()) return@launch

                val currentConfig = config
                val gpsData: GpsData? = gpsManager.lastKnownLocation

                // Convert YUV_420_888 → JPEG bytes
                val jpegBytes = image.toJpegBytes(
                    targetWidth = currentConfig.previewWidth,
                    targetHeight = currentConfig.previewHeight,
                    quality = currentConfig.jpegQuality,
                )

                if (jpegBytes == null) {
                    Timber.w("FrameAnalyzer: Failed to convert frame to JPEG")
                    return@launch
                }

                val payload = FramePayload(
                    frameId = generateFrameId(),
                    deviceId = deviceId,
                    timestamp = System.currentTimeMillis(),
                    gpsData = gpsData,
                    imageBytes = jpegBytes,
                    width = currentConfig.previewWidth,
                    height = currentConfig.previewHeight,
                    jpegQuality = currentConfig.jpegQuality,
                    isOfflineBuffer = !currentConfig.isOnline,
                )

                _frameFlow.emit(payload)

            } catch (e: Exception) {
                Timber.e(e, "FrameAnalyzer: Exception during analysis")
            } finally {
                image.close()
            }
        }
    }

    // ==================== YUV → JPEG Conversion ====================

    @Suppress("DEPRECATION")
    private fun ImageProxy.toJpegBytes(
        targetWidth: Int,
        targetHeight: Int,
        quality: Int,
    ): ByteArray? {
        return try {
            val yuvImage = toYuvImage() ?: return null
            val outputStream = ByteArrayOutputStream()
            yuvImage.compressToJpeg(
                Rect(0, 0, width, height),
                quality,
                outputStream,
            )
            val rawBytes = outputStream.toByteArray()

            // Scale if needed
            if (width != targetWidth || height != targetHeight) {
                val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                    ?: return rawBytes
                val scaled = Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
                val scaledStream = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, scaledStream)
                bitmap.recycle()
                scaled.recycle()
                scaledStream.toByteArray()
            } else {
                rawBytes
            }
        } catch (e: Exception) {
            Timber.e(e, "FrameAnalyzer: YUV→JPEG conversion failed")
            null
        }
    }

    private fun ImageProxy.toYuvImage(): YuvImage? {
        return try {
            val yBuffer = planes[0].buffer
            val uBuffer = planes[1].buffer
            val vBuffer = planes[2].buffer

            val ySize = yBuffer.remaining()
            val uSize = uBuffer.remaining()
            val vSize = vBuffer.remaining()

            val nv21 = ByteArray(ySize + uSize + vSize)
            yBuffer.get(nv21, 0, ySize)
            vBuffer.get(nv21, ySize, vSize)
            uBuffer.get(nv21, ySize + vSize, uSize)

            YuvImage(nv21, ImageFormat.NV21, width, height, null)
        } catch (e: Exception) {
            null
        }
    }
}
