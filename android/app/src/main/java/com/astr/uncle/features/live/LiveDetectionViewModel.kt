package com.astr.uncle.features.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astr.uncle.core.camera.CameraConfig
import com.astr.uncle.core.camera.CameraManager
import com.astr.uncle.core.gps.GpsManager
import com.astr.uncle.core.websocket.WebSocketManager
import com.astr.uncle.data.local.datastore.AppDataStore
import com.astr.uncle.domain.models.DetectionResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LiveDetectionViewModel @Inject constructor(
    private val cameraManager: CameraManager,
    private val webSocketManager: WebSocketManager,
    private val gpsManager: GpsManager,
    private val appDataStore: AppDataStore
) : ViewModel() {

    private val _latestDetection = MutableStateFlow<DetectionResult?>(null)
    val latestDetection: StateFlow<DetectionResult?> = _latestDetection

    init {
        webSocketManager.detectionResults.onEach { detection ->
            _latestDetection.value = detection
        }.launchIn(viewModelScope)

        // Actively collect location updates so FrameAnalyzer can access them
        gpsManager.locationFlow().launchIn(viewModelScope)
    }

    fun startCamera(lifecycleOwner: androidx.lifecycle.LifecycleOwner, previewView: androidx.camera.view.PreviewView) {
        viewModelScope.launch {
            val fps = appDataStore.uploadFpsFlow.firstOrNull() ?: 5
            val quality = appDataStore.jpegQualityFlow.firstOrNull() ?: 75
            val resolutionStr = appDataStore.resolutionFlow.firstOrNull() ?: "960x540"
            val parts = resolutionStr.split("x")
            val width = parts.getOrNull(0)?.toIntOrNull() ?: 960
            val height = parts.getOrNull(1)?.toIntOrNull() ?: 540

            val config = CameraConfig(
                previewWidth = width,
                previewHeight = height,
                uploadFps = fps,
                jpegQuality = quality,
                isOnline = true
            )
            cameraManager.startCamera(lifecycleOwner, previewView, config)
        }
    }

    fun stopCamera() {
        cameraManager.stopCamera()
    }
    
    override fun onCleared() {
        super.onCleared()
        cameraManager.stopCamera()
    }
}

