package com.astr.uncle.features.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astr.uncle.BuildConfig
import com.astr.uncle.core.utils.Constants
import com.astr.uncle.data.local.datastore.AppDataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel to manage loading, modifying, and saving API, WebSocket, and camera options dynamically.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val appDataStore: AppDataStore
) : ViewModel() {

    private val _serverUrl = MutableStateFlow("")
    val serverUrl: StateFlow<String> = _serverUrl

    private val _wsUrl = MutableStateFlow("")
    val wsUrl: StateFlow<String> = _wsUrl

    private val _uploadFps = MutableStateFlow(Constants.UPLOAD_FPS_ONLINE)
    val uploadFps: StateFlow<Int> = _uploadFps

    private val _jpegQuality = MutableStateFlow(Constants.JPEG_QUALITY_DEFAULT)
    val jpegQuality: StateFlow<Int> = _jpegQuality

    private val _resolution = MutableStateFlow("960x540")
    val resolution: StateFlow<String> = _resolution

    private val _isDarkMode = MutableStateFlow(false)
    val isDarkMode: StateFlow<Boolean> = _isDarkMode

    private val _saveSuccess = MutableStateFlow(false)
    val saveSuccess: StateFlow<Boolean> = _saveSuccess

    init {
        loadSettings()
    }

    private fun loadSettings() {
        viewModelScope.launch {
            val savedServer = appDataStore.serverUrlFlow.firstOrNull()
            _serverUrl.value = if (savedServer.isNullOrBlank()) BuildConfig.BASE_URL else savedServer

            val savedWs = appDataStore.wsUrlFlow.firstOrNull()
            _wsUrl.value = if (savedWs.isNullOrBlank()) BuildConfig.WS_URL else savedWs

            _uploadFps.value = appDataStore.uploadFpsFlow.firstOrNull() ?: Constants.UPLOAD_FPS_ONLINE
            _jpegQuality.value = appDataStore.jpegQualityFlow.firstOrNull() ?: Constants.JPEG_QUALITY_DEFAULT
            _resolution.value = appDataStore.resolutionFlow.firstOrNull() ?: "960x540"

            _isDarkMode.value = appDataStore.darkModeFlow.firstOrNull() ?: false
        }
    }

    fun onServerUrlChanged(url: String) {
        _serverUrl.value = url
        _saveSuccess.value = false
    }

    fun onWsUrlChanged(url: String) {
        _wsUrl.value = url
        _saveSuccess.value = false
    }

    fun onUploadFpsChanged(fps: Int) {
        _uploadFps.value = fps
        _saveSuccess.value = false
    }

    fun onJpegQualityChanged(quality: Int) {
        _jpegQuality.value = quality
        _saveSuccess.value = false
    }

    fun onResolutionChanged(res: String) {
        _resolution.value = res
        _saveSuccess.value = false
    }

    fun saveSettings() {
        viewModelScope.launch {
            appDataStore.setServerUrl(_serverUrl.value.trim())
            appDataStore.setWsUrl(_wsUrl.value.trim())
            appDataStore.setUploadFps(_uploadFps.value)
            appDataStore.setJpegQuality(_jpegQuality.value)
            appDataStore.setResolution(_resolution.value)
            _saveSuccess.value = true
        }
    }

    fun restoreDefaults() {
        viewModelScope.launch {
            _serverUrl.value = BuildConfig.BASE_URL
            _wsUrl.value = BuildConfig.WS_URL
            _uploadFps.value = Constants.UPLOAD_FPS_ONLINE
            _jpegQuality.value = Constants.JPEG_QUALITY_DEFAULT
            _resolution.value = "960x540"
            
            appDataStore.setServerUrl("")
            appDataStore.setWsUrl("")
            appDataStore.setUploadFps(Constants.UPLOAD_FPS_ONLINE)
            appDataStore.setJpegQuality(Constants.JPEG_QUALITY_DEFAULT)
            appDataStore.setResolution("960x540")
            _saveSuccess.value = true
        }
    }

    fun onDarkModeToggled(enabled: Boolean) {
        _isDarkMode.value = enabled
        viewModelScope.launch {
            appDataStore.setDarkMode(enabled)
        }
    }
}

