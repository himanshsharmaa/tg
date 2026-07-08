package com.astr.uncle.data.repository

import com.astr.uncle.core.security.TokenStore
import com.astr.uncle.data.remote.AuthApiService
import com.astr.uncle.data.remote.dto.AuthRequestDto
import com.astr.uncle.data.remote.dto.DeviceRegistrationDto
import com.astr.uncle.data.remote.dto.RefreshTokenRequest
import com.astr.uncle.domain.models.UserSession
import com.astr.uncle.domain.repository.AuthRepository
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val authApiService: AuthApiService,
    private val tokenStore: TokenStore
) : AuthRepository {

    private suspend fun getMockSession(): UserSession {
        return UserSession(
            userId = "admin",
            email = "admin@uncle.gov",
            name = "Admin Officer",
            role = "Admin",
            deviceId = tokenStore.getDeviceId() ?: "dummy_device",
            accessToken = "dummy_token",
            refreshToken = "dummy_refresh_token",
            tokenExpiryMs = System.currentTimeMillis() + 1000L * 3600 * 24 * 365,
            stationId = "station_1",
            stationName = "HQ Station"
        )
    }

    override suspend fun loginWithEmail(email: String, password: String): Result<UserSession> {
        return try {
            val mockSession = getMockSession()
            tokenStore.saveTokens(mockSession.accessToken, mockSession.refreshToken, 31536000L)
            Result.success(mockSession)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun loginWithPhone(phone: String, password: String): Result<UserSession> {
        return try {
            val mockSession = getMockSession()
            tokenStore.saveTokens(mockSession.accessToken, mockSession.refreshToken, 31536000L)
            Result.success(mockSession)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun requestOtp(phoneOrEmail: String): Result<Unit> {
        return Result.success(Unit)
    }

    override suspend fun verifyOtp(phoneOrEmail: String, otp: String): Result<UserSession> {
        return try {
            val mockSession = getMockSession()
            tokenStore.saveTokens(mockSession.accessToken, mockSession.refreshToken, 31536000L)
            Result.success(mockSession)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun refreshToken(): Result<String> {
        return Result.success("dummy_token")
    }

    override suspend fun logout() {
        tokenStore.clearSession()
    }

    override suspend fun isLoggedIn(): Boolean {
        return true
    }

    override suspend fun getCurrentSession(): UserSession? {
        return getMockSession()
    }

    override suspend fun registerDevice(session: UserSession): Result<Unit> {
        tokenStore.setDeviceRegistered(true)
        return Result.success(Unit)
    }
}
