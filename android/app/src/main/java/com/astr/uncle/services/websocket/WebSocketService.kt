package com.astr.uncle.services.websocket

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.astr.uncle.BuildConfig
import com.astr.uncle.R
import com.astr.uncle.core.websocket.WebSocketManager
import com.astr.uncle.core.utils.Constants
import com.astr.uncle.core.security.TokenStore
import com.astr.uncle.data.local.datastore.AppDataStore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * Foreground service that maintains the persistent WebSocket connection.
 * Auth-bypass mode: connects directly using device ID from TokenStore.
 */
@AndroidEntryPoint
class WebSocketService : Service() {

    @Inject lateinit var webSocketManager: WebSocketManager
    @Inject lateinit var appDataStore: AppDataStore
    @Inject lateinit var tokenStore: TokenStore

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(Constants.NOTIFICATION_ID_WEBSOCKET, createNotification())
        startWebSocket()
    }

    private fun startWebSocket() {
        serviceScope.launch {
            // Get or generate a stable device ID
            val deviceId = tokenStore.getDeviceId() ?: "device_" + android.os.Build.SERIAL.takeLast(8)

            // Prefer user-configured WS URL from DataStore, fall back to BuildConfig
            val rawWsUrl = appDataStore.wsUrlFlow.firstOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: BuildConfig.WS_URL

            // Build final URL: ensure format is ws://<host>:<port>/ws/<deviceId>
            val wsUrl = buildWsUrl(rawWsUrl, deviceId)

            Timber.i("WebSocketService: Connecting to $wsUrl (device=$deviceId)")
            webSocketManager.connect(wsUrl)
        }
    }

    /**
     * Builds the final WebSocket URL.
     * Always results in: ws://host:port/ws/<deviceId>
     */
    private fun buildWsUrl(base: String, deviceId: String): String {
        val trimmed = base.trimEnd('/')
        return when {
            // Already has /ws/<something> — treat as fully-qualified, just append device id
            trimmed.matches(Regex(".*/ws/.+")) -> trimmed
            // Ends with /ws — append deviceId
            trimmed.endsWith("/ws") -> "$trimmed/$deviceId"
            // Bare base URL — append /ws/<deviceId>
            else -> "$trimmed/ws/$deviceId"
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        webSocketManager.disconnect()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            Constants.NOTIFICATION_CHANNEL_WEBSOCKET,
            getString(R.string.notification_channel_websocket),
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, Constants.NOTIFICATION_CHANNEL_WEBSOCKET)
            .setContentTitle(getString(R.string.notification_websocket_title))
            .setSmallIcon(R.drawable.ic_uncle_logo)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
