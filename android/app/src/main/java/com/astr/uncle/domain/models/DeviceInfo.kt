package com.astr.uncle.domain.models

import android.os.Build

/**
 * Device registration payload sent to the backend.
 */
data class DeviceInfo(
    val deviceId: String,
    val model: String = Build.MODEL,
    val manufacturer: String = Build.MANUFACTURER,
    val osVersion: String = Build.VERSION.RELEASE,
    val sdkVersion: Int = Build.VERSION.SDK_INT,
    val appVersion: String,
    val screenWidth: Int = 0,
    val screenHeight: Int = 0,
    val stationId: String? = null,
)
