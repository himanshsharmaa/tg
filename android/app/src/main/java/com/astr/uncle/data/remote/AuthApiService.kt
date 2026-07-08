package com.astr.uncle.data.remote

import com.astr.uncle.data.remote.dto.AuthRequestDto
import com.astr.uncle.data.remote.dto.AuthResponseDto
import com.astr.uncle.data.remote.dto.DeviceRegistrationDto
import com.astr.uncle.data.remote.dto.RefreshTokenRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

interface AuthApiService {
    @POST("auth/login")
    suspend fun login(@Body request: AuthRequestDto): Response<AuthResponseDto>

    @POST("auth/refresh")
    suspend fun refreshToken(@Body request: RefreshTokenRequest): Response<AuthResponseDto>

    @POST("auth/otp/request")
    suspend fun requestOtp(@Body request: AuthRequestDto): Response<Unit>

    @POST("auth/otp/verify")
    suspend fun verifyOtp(@Body request: AuthRequestDto): Response<AuthResponseDto>

    @POST("devices/register")
    suspend fun registerDevice(@Body request: DeviceRegistrationDto): Response<Unit>
}
