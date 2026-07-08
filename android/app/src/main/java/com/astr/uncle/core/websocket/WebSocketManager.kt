package com.astr.uncle.core.websocket

import com.astr.uncle.core.utils.Constants
import com.astr.uncle.domain.models.DetectionResult
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlin.math.pow

/**
 * Manages a persistent OkHttp WebSocket connection with:
 * - Automatic reconnect with exponential backoff
 * - Heartbeat pings every 30 seconds
 * - Binary frame upload
 * - Server response parsing → DetectionResult
 *
 * Thread-safe. Callers observe [connectionState] and [detectionResults].
 */
@Singleton
class WebSocketManager @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val heartbeatController: HeartbeatController,
    private val gson: Gson,
) {
    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var webSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var reconnectAttempt = 0
    private var shouldReconnect = false

    @Volatile
    private var wsUrl: String = ""

    // ==================== Public Observables ====================

    private val _connectionState = MutableStateFlow<WebSocketState>(WebSocketState.Disconnected)
    val connectionState: StateFlow<WebSocketState> = _connectionState

    private val _detectionResults = MutableSharedFlow<DetectionResult>(
        replay = 0,
        extraBufferCapacity = 50,
    )
    val detectionResults: SharedFlow<DetectionResult> = _detectionResults

    private val _uploadLatencyMs = MutableStateFlow(0L)
    val uploadLatencyMs: StateFlow<Long> = _uploadLatencyMs

    // Frame send timestamps for latency tracking
    private val frameSendTimes = java.util.concurrent.ConcurrentHashMap<String, Long>()

    // ==================== Connection Management ====================

    fun connect(url: String) {
        wsUrl = url
        shouldReconnect = true
        reconnectAttempt = 0
        doConnect()
    }

    fun disconnect() {
        shouldReconnect = false
        reconnectJob?.cancel()
        heartbeatController.stop()
        webSocket?.close(1000, "User disconnected")
        webSocket = null
        frameSendTimes.clear()
        _connectionState.value = WebSocketState.Disconnected
        Timber.i("WebSocketManager: Disconnected cleanly")
    }

    private fun doConnect() {
        if (wsUrl.isBlank()) return
        _connectionState.value = WebSocketState.Connecting

        val request = Request.Builder()
            .url(wsUrl)
            .addHeader("ngrok-skip-browser-warning", "true")
            .build()
        webSocket = okHttpClient.newWebSocket(request, createListener())
    }

    private fun scheduleReconnect() {
        if (!shouldReconnect) return
        reconnectJob?.cancel()
        reconnectJob = managerScope.launch {
            reconnectAttempt++
            val delayMs = calculateBackoffDelay(reconnectAttempt)
            _connectionState.value = WebSocketState.Reconnecting(reconnectAttempt, delayMs)
            Timber.i("WebSocketManager: Reconnecting in ${delayMs}ms (attempt $reconnectAttempt)")
            delay(delayMs)
            doConnect()
        }
    }

    private fun calculateBackoffDelay(attempt: Int): Long {
        val base = Constants.WS_RECONNECT_DELAY_MS
        val max = Constants.WS_MAX_RECONNECT_DELAY_MS
        val delay = (base * Constants.WS_RECONNECT_BACKOFF_FACTOR.pow(attempt - 1)).toLong()
        return min(delay, max)
    }

    // ==================== Frame Upload ====================

    /**
     * Sends a raw binary frame payload over the WebSocket.
     * @param frameId used for latency tracking
     * @return true if successfully queued, false if not connected
     */
    fun sendFrame(frameId: String, payload: ByteString): Boolean {
        val ws = webSocket
        if (ws == null || _connectionState.value !is WebSocketState.Connected) {
            return false
        }
        val now = System.currentTimeMillis()
        frameSendTimes[frameId] = now
        
        // Prune old entries to prevent memory leaks (older than 30 seconds)
        if (frameSendTimes.size > 100) {
            frameSendTimes.entries.removeIf { now - it.value > 30000L }
        }
        
        return ws.send(payload)
    }

    fun sendText(message: String): Boolean {
        return webSocket?.send(message) ?: false
    }

    // ==================== WebSocket Listener ====================

    private fun createListener() = object : WebSocketListener() {

        override fun onOpen(webSocket: WebSocket, response: Response) {
            Timber.i("WebSocketManager: Connected to $wsUrl")
            reconnectAttempt = 0
            _connectionState.value = WebSocketState.Connected
            heartbeatController.start(managerScope, webSocket)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            handleTextMessage(text)
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            handleTextMessage(bytes.utf8())
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            Timber.i("WebSocketManager: Closing — code=$code, reason=$reason")
            heartbeatController.stop()
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            Timber.i("WebSocketManager: Closed")
            _connectionState.value = WebSocketState.Disconnected
            if (shouldReconnect && code != 1000) {
                scheduleReconnect()
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            Timber.e(t, "WebSocketManager: Connection failure")
            heartbeatController.stop()
            _connectionState.value = WebSocketState.Failed(t.message ?: "Unknown error")
            if (shouldReconnect) {
                scheduleReconnect()
            }
        }
    }

    // ==================== Response Handling ====================

    private fun handleTextMessage(text: String) {
        try {
            // Handle server heartbeat acknowledgement and legacy pong
            if (text.contains("\"type\":\"heartbeat_ack\"") || text.contains("\"type\":\"pong\"")) {
                Timber.v("WebSocketManager: Heartbeat acknowledged by server")
                return
            }

            val result = gson.fromJson(text, DetectionResult::class.java)

            // Calculate latency if we have a matching frame ID
            result.frameId?.let { id ->
                val sendTime = frameSendTimes.remove(id)
                if (sendTime != null) {
                    _uploadLatencyMs.value = System.currentTimeMillis() - sendTime
                }
            }

            managerScope.launch {
                _detectionResults.emit(result)
            }
        } catch (e: Exception) {
            Timber.w("WebSocketManager: Could not parse server message: $text")
        }
    }

    val isConnected: Boolean get() = _connectionState.value is WebSocketState.Connected
}
