package com.astr.uncle.data.local.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import com.astr.uncle.core.utils.Constants
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class AppDataStore @Inject constructor(
    @Named("encrypted") private val dataStore: DataStore<Preferences>
) {
    private val uploadFpsKey = intPreferencesKey(Constants.PREF_UPLOAD_FPS)
    private val jpegQualityKey = intPreferencesKey(Constants.PREF_JPEG_QUALITY)
    private val serverUrlKey = stringPreferencesKey(Constants.PREF_SERVER_URL)
    private val wsUrlKey = stringPreferencesKey(Constants.PREF_WS_URL)
    private val resolutionKey = stringPreferencesKey(Constants.PREF_RESOLUTION)
    private val darkModeKey = booleanPreferencesKey("dark_mode")

    val uploadFpsFlow: Flow<Int> = dataStore.data.map { prefs ->
        prefs[uploadFpsKey] ?: Constants.UPLOAD_FPS_ONLINE
    }

    val jpegQualityFlow: Flow<Int> = dataStore.data.map { prefs ->
        prefs[jpegQualityKey] ?: Constants.JPEG_QUALITY_DEFAULT
    }

    val serverUrlFlow: Flow<String?> = dataStore.data.map { prefs ->
        prefs[serverUrlKey]
    }

    val wsUrlFlow: Flow<String?> = dataStore.data.map { prefs ->
        prefs[wsUrlKey]
    }
    
    val resolutionFlow: Flow<String> = dataStore.data.map { prefs ->
        prefs[resolutionKey] ?: "960x540"
    }

    val darkModeFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[darkModeKey] ?: false
    }

    suspend fun setUploadFps(fps: Int) {
        dataStore.edit { prefs -> prefs[uploadFpsKey] = fps }
    }

    suspend fun setJpegQuality(quality: Int) {
        dataStore.edit { prefs -> prefs[jpegQualityKey] = quality }
    }

    suspend fun setServerUrl(url: String) {
        dataStore.edit { prefs -> prefs[serverUrlKey] = url }
    }

    suspend fun setWsUrl(url: String) {
        dataStore.edit { prefs -> prefs[wsUrlKey] = url }
    }
    
    suspend fun setResolution(resolution: String) {
        dataStore.edit { prefs -> prefs[resolutionKey] = resolution }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[darkModeKey] = enabled }
    }
}
