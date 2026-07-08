package com.astr.uncle.domain.repository

import com.astr.uncle.domain.models.UserSession

interface AuthRepository {
    suspend fun loginWithEmail(email: String, password: String): Result<UserSession>
    suspend fun loginWithPhone(phone: String, password: String): Result<UserSession>
    suspend fun requestOtp(phoneOrEmail: String): Result<Unit>
    suspend fun verifyOtp(phoneOrEmail: String, otp: String): Result<UserSession>
    suspend fun refreshToken(): Result<String>
    suspend fun logout()
    suspend fun isLoggedIn(): Boolean
    suspend fun getCurrentSession(): UserSession?
    suspend fun registerDevice(session: UserSession): Result<Unit>
}
