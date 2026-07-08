package com.astr.uncle.features.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astr.uncle.core.camera.CameraManager
import com.astr.uncle.core.gps.GpsManager
import com.astr.uncle.core.network.NetworkMonitor
import com.astr.uncle.core.websocket.WebSocketManager
import com.astr.uncle.domain.repository.BufferRepository
import com.astr.uncle.domain.repository.EvidenceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

import kotlinx.coroutines.flow.map

@HiltViewModel
class DashboardViewModel @Inject constructor(
    networkMonitor: NetworkMonitor,
    cameraManager: CameraManager,
    webSocketManager: WebSocketManager,
    gpsManager: GpsManager,
    private val bufferRepository: BufferRepository,
    private val evidenceRepository: EvidenceRepository,
    private val appDataStore: com.astr.uncle.data.local.datastore.AppDataStore
) : ViewModel() {

    val isDarkMode = appDataStore.darkModeFlow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), false
    )

    init {
        viewModelScope.launch {
            try {
                evidenceRepository.syncEvidenceFromServer()
            } catch (e: Exception) {
                // Log or handle silently
            }
        }
    }

    fun toggleDarkMode() {
        viewModelScope.launch {
            appDataStore.setDarkMode(!isDarkMode.value)
        }
    }

    val isOnline = networkMonitor.isOnline.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), true
    )

    val wsState = webSocketManager.connectionState.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), com.astr.uncle.core.websocket.WebSocketState.Disconnected
    )

    val gpsState = gpsManager.gpsState.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), GpsManager.GpsState.Waiting
    )

    val cameraRunning = cameraManager.isRunning.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), false
    )

    val pendingFramesCount = bufferRepository.getPendingCountFlow().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), 0
    )

    val totalEvidenceCount = evidenceRepository.getTotalCountFlow().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), 0
    )

    val latestEvidenceLogs = evidenceRepository.getAllEvidence().map { list ->
        list.take(4)
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
}
