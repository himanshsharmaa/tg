package com.astr.uncle.core.gps

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.astr.uncle.core.utils.Constants
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * GPS Manager using Fused Location Provider.
 *
 * Emits location updates at 1 Hz. The last known location is always
 * available synchronously via [lastKnownLocation] for frame tagging.
 */
@Singleton
class GpsManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val fusedClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)

    private val _gpsState = MutableStateFlow<GpsState>(GpsState.Waiting)
    val gpsState: StateFlow<GpsState> = _gpsState

    @Volatile
    var lastKnownLocation: GpsData? = null
        private set

    sealed class GpsState {
        object Waiting : GpsState()
        data class Active(val data: GpsData) : GpsState()
        data class Error(val message: String) : GpsState()
        val isActive: Boolean get() = this is Active
        val displayAccuracy: String get() = if (this is Active) "±${data.accuracy.toInt()}m" else "N/A"
    }

    // ==================== Location Flow ====================

    @SuppressLint("MissingPermission")
    fun locationFlow(): Flow<GpsData> = callbackFlow {
        val request = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            Constants.GPS_UPDATE_INTERVAL_MS,
        )
            .setMinUpdateIntervalMillis(Constants.GPS_FASTEST_INTERVAL_MS)
            .setMinUpdateDistanceMeters(0f)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { location ->
                    val gpsData = location.toGpsData()
                    lastKnownLocation = gpsData
                    _gpsState.value = GpsState.Active(gpsData)
                    trySend(gpsData)
                }
            }
        }

        try {
            fusedClient.requestLocationUpdates(
                request,
                callback,
                Looper.getMainLooper(),
            )
            Timber.i("GpsManager: Location updates started")
        } catch (e: SecurityException) {
            Timber.e(e, "GpsManager: Location permission not granted")
            _gpsState.value = GpsState.Error("Location permission denied")
        }

        awaitClose {
            fusedClient.removeLocationUpdates(callback)
            Timber.i("GpsManager: Location updates stopped")
        }
    }

    @SuppressLint("MissingPermission")
    fun fetchLastKnownLocation(onResult: (GpsData?) -> Unit) {
        fusedClient.lastLocation.addOnSuccessListener { location ->
            val gpsData = location?.toGpsData()
            lastKnownLocation = gpsData
            onResult(gpsData)
        }.addOnFailureListener {
            Timber.w("GpsManager: Failed to fetch last location")
            onResult(null)
        }
    }

    // ==================== Conversion ====================

    private fun Location.toGpsData() = GpsData(
        latitude = latitude,
        longitude = longitude,
        accuracy = accuracy,
        speed = speed,
        heading = bearing,
        altitude = altitude,
        timestamp = time,
        provider = provider ?: "fused",
    )
}
