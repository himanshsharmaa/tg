package com.astr.uncle.data.remote

import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.GET
import retrofit2.http.Query
import com.google.gson.annotations.SerializedName

interface FrameUploadApiService {
    @POST("frames/upload")
    suspend fun uploadFrame(
        @Header("X-Device-ID") deviceId: String,
        @Header("X-Frame-ID") frameId: String,
        @Header("X-Timestamp") timestamp: Long,
        @Header("X-GPS-Lat") lat: Double,
        @Header("X-GPS-Lng") lng: Double,
        @Body imageBytes: RequestBody
    ): Response<Unit>

    @GET("admin/violations")
    suspend fun getViolations(
        @Query("limit") limit: Int = 100
    ): Response<List<ViolationDto>>

    @GET("admin/violations/export")
    suspend fun exportViolations(
        @Query("violation_type") violationType: String? = null,
        @Query("is_validated") isValidated: Boolean? = null
    ): Response<okhttp3.ResponseBody>

    @GET
    suspend fun downloadFile(
        @retrofit2.http.Url url: String
    ): Response<okhttp3.ResponseBody>
}

data class ViolationDto(
    @SerializedName("id") val id: Int,
    @SerializedName("frame_id") val frameId: String,
    @SerializedName("track_id") val trackId: String?,
    @SerializedName("violation_type") val violationType: String,
    @SerializedName("confidence") val confidence: Float,
    @SerializedName("plate_number") val plateNumber: String?,
    @SerializedName("is_validated") val isValidated: Boolean,
    @SerializedName("created_at") val createdAt: String?,
    @SerializedName("device_id") val deviceId: String,
    @SerializedName("timestamp") val timestamp: String?,
    @SerializedName("latitude") val latitude: Double?,
    @SerializedName("longitude") val longitude: Double?,
    @SerializedName("original_frame_url") val originalFrameUrl: String?,
    @SerializedName("vehicle_crop_url") val vehicleCropUrl: String?,
    @SerializedName("plate_crop_url") val plateCropUrl: String?
)
