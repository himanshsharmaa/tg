package com.astr.uncle.core.websocket

/**
 * Represents all possible states of the WebSocket connection.
 */
sealed class WebSocketState {
    /** Successfully connected and authenticated */
    object Connected : WebSocketState()

    /** Cleanly disconnected (user-initiated or graceful shutdown) */
    object Disconnected : WebSocketState()

    /** Attempting to reconnect after an unexpected disconnect */
    data class Reconnecting(val attempt: Int, val delayMs: Long) : WebSocketState()

    /** Persistent failure after max retries */
    data class Failed(val reason: String) : WebSocketState()

    /** Sending initial connection / handshake */
    object Connecting : WebSocketState()

    val isConnected: Boolean get() = this is Connected
    val isHealthy: Boolean get() = this is Connected
    val displayLabel: String get() = when (this) {
        is Connected -> "Connected"
        is Disconnected -> "Disconnected"
        is Reconnecting -> "Reconnecting (${attempt})"
        is Failed -> "Failed"
        is Connecting -> "Connecting…"
    }
}
