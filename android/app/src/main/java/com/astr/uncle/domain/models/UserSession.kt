package com.astr.uncle.domain.models

/**
 * Represents an authenticated user session.
 */
data class UserSession(
    val userId: String,
    val email: String,
    val name: String,
    val role: String,
    val deviceId: String,
    val accessToken: String,
    val refreshToken: String,
    val tokenExpiryMs: Long,
    val stationId: String? = null,
    val stationName: String? = null,
)
