package com.astr.uncle.core.websocket

import com.astr.uncle.core.utils.Constants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.WebSocket
import timber.log.Timber
import javax.inject.Inject

/**
 * Sends periodic ping frames over the WebSocket to keep the connection alive.
 * Cancellable via [stop].
 */
class HeartbeatController @Inject constructor() {

    private var heartbeatJob: Job? = null

    fun start(scope: CoroutineScope, webSocket: WebSocket) {
        stop()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(Constants.WS_HEARTBEAT_INTERVAL_MS)
                try {
                    val sent = webSocket.send("""{"type":"heartbeat","timestamp":${System.currentTimeMillis()}}""")
                    if (sent) {
                        Timber.v("HeartbeatController: Ping sent")
                    } else {
                        Timber.w("HeartbeatController: Ping failed — socket may be closing")
                    }
                } catch (e: Exception) {
                    Timber.e(e, "HeartbeatController: Exception during ping")
                    break
                }
            }
        }
    }

    fun stop() {
        heartbeatJob?.cancel()
        heartbeatJob = null
    }
}
