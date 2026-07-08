package com.astr.uncle.data.remote.dto

import com.google.gson.annotations.SerializedName

data class DeviceRegistrationDto(
    @SerializedName("device_id") val deviceId: String,
    @SerializedName("name") val name: String,
    @SerializedName("model") val model: String,
    @SerializedName("manufacturer") val manufacturer: String,
    @SerializedName("os_version") val osVersion: String,
    @SerializedName("sdk_version") val sdkVersion: Int,
    @SerializedName("app_version") val appVersion: String,
    @SerializedName("screen_width") val screenWidth: Int,
    @SerializedName("screen_height") val screenHeight: Int,
    @SerializedName("station_id") val stationId: String?
)
