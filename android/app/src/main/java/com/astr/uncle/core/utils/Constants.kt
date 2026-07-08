package com.astr.uncle.core.utils

object Constants {

    // ==================== App ====================
    const val APP_NAME = "UNCLE"
    const val PACKAGE_NAME = "com.astr.uncle"

    // ==================== Camera ====================
    const val DEFAULT_PREVIEW_FPS = 30
    const val UPLOAD_FPS_ONLINE = 2
    const val UPLOAD_FPS_OFFLINE = 2

    // Resolutions (width x height)
    val RESOLUTION_HIGH = Pair(1280, 720)
    val RESOLUTION_DEFAULT = Pair(960, 540)
    val RESOLUTION_LOW = Pair(640, 640)

    const val JPEG_QUALITY_DEFAULT = 75
    const val JPEG_QUALITY_OFFLINE = 65
    const val JPEG_QUALITY_MIN = 60
    const val JPEG_QUALITY_MAX = 85

    // ==================== Storage ====================
    const val MAX_BUFFER_BYTES = 200L * 1024 * 1024          // 200 MB
    const val PRUNE_THRESHOLD_BYTES = 180L * 1024 * 1024     // 180 MB — start pruning
    const val MAX_OFFLINE_DURATION_MINUTES = 10L
    const val FRAMES_DIR_NAME = "uncle_frames"
    const val EVIDENCE_DIR_NAME = "uncle_evidence"

    // ==================== WebSocket ====================
    const val WS_HEARTBEAT_INTERVAL_MS = 30_000L
    const val WS_RECONNECT_DELAY_MS = 2_000L
    const val WS_MAX_RECONNECT_DELAY_MS = 30_000L
    const val WS_RECONNECT_BACKOFF_FACTOR = 1.5
    const val WS_PING_TIMEOUT_MS = 10_000L

    // ==================== Upload ====================
    const val UPLOAD_TIMEOUT_MS = 5_000L
    const val UPLOAD_QUEUE_MAX_SIZE = 30
    const val UPLOAD_RETRY_COUNT = 3

    // ==================== GPS ====================
    const val GPS_UPDATE_INTERVAL_MS = 1_000L
    const val GPS_FASTEST_INTERVAL_MS = 500L
    const val GPS_MIN_ACCURACY_METERS = 50f

    // ==================== Network ====================
    const val HTTP_TIMEOUT_CONNECT_S = 15L
    const val HTTP_TIMEOUT_READ_S = 30L
    const val HTTP_TIMEOUT_WRITE_S = 30L

    // ==================== Auth ====================
    const val TOKEN_REFRESH_THRESHOLD_MS = 5 * 60 * 1000L    // 5 minutes before expiry
    const val SESSION_TIMEOUT_MS = 24 * 60 * 60 * 1000L      // 24 hours

    // ==================== DataStore Keys ====================
    const val PREF_ACCESS_TOKEN = "access_token"
    const val PREF_REFRESH_TOKEN = "refresh_token"
    const val PREF_TOKEN_EXPIRY = "token_expiry"
    const val PREF_USER_EMAIL = "user_email"
    const val PREF_DEVICE_ID = "device_id"
    const val PREF_DEVICE_REGISTERED = "device_registered"
    const val PREF_REMEMBER_SESSION = "remember_session"
    const val PREF_UPLOAD_FPS = "upload_fps"
    const val PREF_JPEG_QUALITY = "jpeg_quality"
    const val PREF_RESOLUTION = "resolution"
    const val PREF_SERVER_URL = "server_url"
    const val PREF_WS_URL = "ws_url"

    // ==================== WorkManager Tags ====================
    const val WORK_TAG_SYNC = "uncle_sync"
    const val WORK_TAG_CLEANUP = "uncle_cleanup"
    const val WORK_NAME_SYNC = "uncle_periodic_sync"
    const val WORK_NAME_CLEANUP = "uncle_periodic_cleanup"

    // ==================== Notification ====================
    const val NOTIFICATION_CHANNEL_UPLOAD = "uncle_upload"
    const val NOTIFICATION_CHANNEL_WEBSOCKET = "uncle_websocket"
    const val NOTIFICATION_CHANNEL_SYNC = "uncle_sync"
    const val NOTIFICATION_ID_UPLOAD = 1001
    const val NOTIFICATION_ID_WEBSOCKET = 1002
    const val NOTIFICATION_ID_SYNC = 1003

    // ==================== Database ====================
    const val DB_NAME = "uncle_database"
    const val DB_VERSION = 3

    // ==================== Frame Headers ====================
    const val HEADER_DEVICE_ID = "X-Device-ID"
    const val HEADER_FRAME_ID = "X-Frame-ID"
    const val HEADER_TIMESTAMP = "X-Timestamp"
    const val HEADER_GPS_LAT = "X-GPS-Lat"
    const val HEADER_GPS_LNG = "X-GPS-Lng"

    // ==================== Violation Types (future-proofed) ====================
    const val VIOLATION_NO_HELMET = "NO_HELMET"
    const val VIOLATION_TRIPLE_RIDING = "TRIPLE_RIDING"
    const val VIOLATION_DOUBLE_RIDING = "DOUBLE_RIDING"
    const val VIOLATION_WRONG_LANE = "WRONG_LANE"
    const val VIOLATION_SIGNAL_JUMP = "SIGNAL_JUMP"

    // ==================== OSMDroid ====================
    const val MAP_DEFAULT_ZOOM = 15.0
    const val MAP_TILE_CACHE_MB = 100
}
