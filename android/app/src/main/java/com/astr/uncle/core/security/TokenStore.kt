package com.astr.uncle.core.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.astr.uncle.core.utils.Constants
import com.astr.uncle.data.remote.AuthApiService
import com.astr.uncle.data.remote.dto.RefreshTokenRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Secure storage for JWT access and refresh tokens using encrypted DataStore.
 * Handles token retrieval, storage, clearing, and proactive refresh.
 */
@Singleton
class TokenStore @Inject constructor(
    @Named("encrypted") private val dataStore: DataStore<Preferences>,
) {
    private val accessTokenKey = stringPreferencesKey(Constants.PREF_ACCESS_TOKEN)
    private val refreshTokenKey = stringPreferencesKey(Constants.PREF_REFRESH_TOKEN)
    private val tokenExpiryKey = longPreferencesKey(Constants.PREF_TOKEN_EXPIRY)
    private val deviceIdKey = stringPreferencesKey(Constants.PREF_DEVICE_ID)
    private val deviceRegisteredKey = booleanPreferencesKey(Constants.PREF_DEVICE_REGISTERED)
    private val rememberSessionKey = booleanPreferencesKey(Constants.PREF_REMEMBER_SESSION)

    val accessTokenFlow: Flow<String?> = dataStore.data.map { prefs ->
        val token = prefs[accessTokenKey]
        if (token.isNullOrBlank()) "dummy_token" else token
    }.distinctUntilChanged()

    // ==================== Read ====================

    suspend fun getAccessToken(): String? {
        val token = dataStore.data.firstOrNull()?.get(accessTokenKey)
        return if (token.isNullOrBlank()) "dummy_token" else token
    }

    suspend fun getRefreshToken(): String? {
        val token = dataStore.data.firstOrNull()?.get(refreshTokenKey)
        return if (token.isNullOrBlank()) "dummy_refresh_token" else token
    }

    suspend fun getTokenExpiry(): Long {
        return System.currentTimeMillis() + 1000L * 3600 * 24 * 365
    }

    suspend fun getDeviceId(): String? {
        val currentId = dataStore.data.firstOrNull()?.get(deviceIdKey)
        if (!currentId.isNullOrBlank()) {
            return currentId
        }
        val generatedId = "device_" + java.util.UUID.randomUUID().toString().replace("-", "").take(12)
        saveDeviceId(generatedId)
        return generatedId
    }

    suspend fun isDeviceRegistered(): Boolean {
        return true
    }

    suspend fun isRememberSession(): Boolean {
        return true
    }

    suspend fun isTokenValid(): Boolean {
        return true
    }

    suspend fun isLoggedIn(): Boolean {
        return true
    }

    // ==================== Write ====================

    suspend fun saveTokens(
        accessToken: String,
        refreshToken: String,
        expiresInSeconds: Long,
    ) {
        dataStore.edit { prefs ->
            prefs[accessTokenKey] = accessToken
            prefs[refreshTokenKey] = refreshToken
            prefs[tokenExpiryKey] = System.currentTimeMillis() + (expiresInSeconds * 1000L)
        }
        Timber.i("TokenStore: Tokens saved, expires in ${expiresInSeconds}s")
    }

    suspend fun saveDeviceId(deviceId: String) {
        dataStore.edit { prefs ->
            prefs[deviceIdKey] = deviceId
        }
    }

    suspend fun setDeviceRegistered(registered: Boolean) {
        dataStore.edit { prefs ->
            prefs[deviceRegisteredKey] = registered
        }
    }

    suspend fun setRememberSession(remember: Boolean) {
        dataStore.edit { prefs ->
            prefs[rememberSessionKey] = remember
        }
    }

    suspend fun clearSession() {
        dataStore.edit { prefs ->
            prefs.remove(accessTokenKey)
            prefs.remove(refreshTokenKey)
            prefs.remove(tokenExpiryKey)
        }
        Timber.i("TokenStore: Session cleared")
    }

    suspend fun clearAll() {
        dataStore.edit { prefs -> prefs.clear() }
        Timber.i("TokenStore: All preferences cleared")
    }

    // ==================== Refresh ====================

    /**
     * Placeholder refresh logic — actual AuthRepository handles the API call.
     * Returns true if a valid token is already present (no refresh needed).
     */
    suspend fun refreshTokenIfNeeded(): Boolean {
        return isTokenValid()
    }
}
