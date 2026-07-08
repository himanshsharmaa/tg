package com.astr.uncle.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Observes network connectivity state using ConnectivityManager callbacks.
 * Emits [NetworkStatus] updates as a cold Flow.
 */
@Singleton
class NetworkMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    sealed class NetworkStatus {
        object Available : NetworkStatus()
        object Unavailable : NetworkStatus()
        data class CapabilitiesChanged(
            val hasWifi: Boolean,
            val hasCellular: Boolean,
            val hasVpn: Boolean,
            val bandwidthKbps: Int,
        ) : NetworkStatus()

        val isOnline: Boolean get() = this != Unavailable
    }

    val networkStatus: Flow<NetworkStatus> = callbackFlow {
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                Timber.d("NetworkMonitor: Network available")
                trySend(NetworkStatus.Available)
            }

            override fun onLost(network: Network) {
                Timber.d("NetworkMonitor: Network lost")
                trySend(NetworkStatus.Unavailable)
            }

            override fun onCapabilitiesChanged(
                network: Network,
                capabilities: NetworkCapabilities,
            ) {
                trySend(
                    NetworkStatus.CapabilitiesChanged(
                        hasWifi = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                        hasCellular = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                        hasVpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
                        bandwidthKbps = capabilities.linkDownstreamBandwidthKbps,
                    )
                )
            }

            override fun onUnavailable() {
                trySend(NetworkStatus.Unavailable)
            }
        }

        connectivityManager.registerNetworkCallback(request, callback)

        // Emit current state immediately
        if (isCurrentlyConnected()) {
            trySend(NetworkStatus.Available)
        } else {
            trySend(NetworkStatus.Unavailable)
        }

        awaitClose {
            connectivityManager.unregisterNetworkCallback(callback)
        }
    }.distinctUntilChanged()

    /** Simple boolean flow — true when connected */
    val isOnline: Flow<Boolean> = networkStatus.map { it.isOnline }.distinctUntilChanged()

    fun isCurrentlyConnected(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
