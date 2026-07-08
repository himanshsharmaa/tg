package com.astr.uncle.data.repository

import com.astr.uncle.core.websocket.WebSocketManager
import com.astr.uncle.data.remote.FrameUploadApiService
import com.astr.uncle.domain.models.FramePayload
import com.astr.uncle.domain.repository.FrameUploadRepository
import com.astr.uncle.core.security.TokenStore
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.toByteString
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FrameUploadRepositoryImpl @Inject constructor(
    private val webSocketManager: WebSocketManager,
    private val frameUploadApiService: FrameUploadApiService,
    private val tokenStore: TokenStore
) : FrameUploadRepository {

    override suspend fun uploadFrame(payload: FramePayload): Result<Unit> {
        return try {
            val targetDeviceId = if (payload.deviceId.isBlank() || payload.deviceId == "unknown") {
                tokenStore.getDeviceId() ?: "unknown"
            } else {
                payload.deviceId
            }
            
            // Build JSON metadata
            val metadataObj = org.json.JSONObject().apply {
                put("device_id", targetDeviceId)
                put("frame_id", payload.frameId)
                put("timestamp", payload.timestamp)
                if (payload.gpsData != null) {
                    put("latitude", payload.gpsData.latitude)
                    put("longitude", payload.gpsData.longitude)
                    put("speed", payload.gpsData.speed)
                }
            }
            val jsonBytes = metadataObj.toString().toByteArray(Charsets.UTF_8)
            
            // Construct binary packet: [4-byte length] + [json_bytes] + [image_bytes]
            val buffer = okio.Buffer()
            buffer.writeInt(jsonBytes.size) // Big-endian by default in okio
            buffer.write(jsonBytes)
            buffer.write(payload.imageBytes)
            
            val sent = webSocketManager.sendFrame(payload.frameId, buffer.readByteString())
            if (sent) {
                Result.success(Unit)
            } else {
                Result.failure(Exception("WebSocket disconnected or failed to send"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun uploadFrameHttp(payload: FramePayload): Result<Unit> {
        return try {
            val targetDeviceId = if (payload.deviceId.isBlank() || payload.deviceId == "unknown") {
                tokenStore.getDeviceId() ?: "unknown"
            } else {
                payload.deviceId
            }
            val requestBody = payload.imageBytes.toRequestBody("image/jpeg".toMediaTypeOrNull())
            val response = frameUploadApiService.uploadFrame(
                deviceId = targetDeviceId,
                frameId = payload.frameId,
                timestamp = payload.timestamp,
                lat = payload.gpsData?.latitude ?: 0.0,
                lng = payload.gpsData?.longitude ?: 0.0,
                imageBytes = requestBody
            )
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception("HTTP upload failed: ${response.code()}"))
            }
        } catch (e: Exception) {
            Timber.e(e, "HTTP upload exception")
            Result.failure(e)
        }
    }

    override fun isWebSocketConnected(): Boolean {
        return webSocketManager.isConnected
    }
}
