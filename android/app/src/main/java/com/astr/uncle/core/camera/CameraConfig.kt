package com.astr.uncle.core.camera

/**
 * Configuration for the camera pipeline.
 * Encapsulates resolution, FPS, and compression settings.
 */
data class CameraConfig(
    val previewWidth: Int = 960,
    val previewHeight: Int = 540,
    val uploadFps: Int = 5,
    val jpegQuality: Int = 75,
    val isOnline: Boolean = true,
) {
    companion object {
        /** Default online configuration: 960×540, 5 FPS, quality 75 */
        fun online() = CameraConfig(
            previewWidth = 960,
            previewHeight = 540,
            uploadFps = 5,
            jpegQuality = 75,
            isOnline = true,
        )

        /** Offline buffer configuration: 640×640, 2 FPS, quality 65 */
        fun offline() = CameraConfig(
            previewWidth = 640,
            previewHeight = 640,
            uploadFps = 2,
            jpegQuality = 65,
            isOnline = false,
        )

        /** High quality configuration: 1920x1080 */
        fun highQuality() = CameraConfig(
            previewWidth = 1920,
            previewHeight = 1080,
            uploadFps = 5,
            jpegQuality = 80,
            isOnline = true,
        )
    }
}
