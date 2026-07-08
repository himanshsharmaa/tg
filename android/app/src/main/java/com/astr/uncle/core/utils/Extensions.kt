package com.astr.uncle.core.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onEach
import timber.log.Timber

// ==================== Bitmap Extensions ====================

/**
 * Compresses a Bitmap to a JPEG byte array.
 * @param quality 0-100, higher = better quality, larger file
 */
fun Bitmap.toJpegByteArray(quality: Int = 75): ByteArray {
    val outputStream = ByteArrayOutputStream()
    compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(0, 100), outputStream)
    return outputStream.toByteArray()
}

/**
 * Scales bitmap to the target dimensions without distortion.
 */
fun Bitmap.scaleTo(targetWidth: Int, targetHeight: Int): Bitmap {
    return Bitmap.createScaledBitmap(this, targetWidth, targetHeight, true)
}

fun ByteArray.toBitmap(): Bitmap = BitmapFactory.decodeByteArray(this, 0, size)

// ==================== Long / Size Extensions ====================

fun Long.toMb(): Float = this / (1024f * 1024f)

fun Long.toReadableSize(): String {
    return when {
        this >= 1024 * 1024 * 1024 -> "%.1f GB".format(this / (1024.0 * 1024.0 * 1024.0))
        this >= 1024 * 1024 -> "%.1f MB".format(this / (1024.0 * 1024.0))
        this >= 1024 -> "%.1f KB".format(this / 1024.0)
        else -> "$this B"
    }
}

// ==================== Date / Time Extensions ====================

private val ISO_FORMAT = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
private val DISPLAY_FORMAT = SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.getDefault())
private val FILE_FORMAT = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)

fun Long.toIsoString(): String = ISO_FORMAT.format(Date(this))
fun Long.toDisplayString(): String = DISPLAY_FORMAT.format(Date(this))
fun Long.toFileNameString(): String = FILE_FORMAT.format(Date(this))

// ==================== String Extensions ====================

fun String.isValidEmail(): Boolean =
    android.util.Patterns.EMAIL_ADDRESS.matcher(this).matches()

fun String.isValidPhone(): Boolean =
    length == 10 && all { it.isDigit() }

fun String.maskEmail(): String {
    val parts = split("@")
    if (parts.size != 2) return this
    val name = parts[0]
    val domain = parts[1]
    return if (name.length <= 2) "${name}***@$domain"
    else "${name.first()}${"*".repeat(name.length - 2)}${name.last()}@$domain"
}

// ==================== UUID ====================

fun generateFrameId(): String = UUID.randomUUID().toString().replace("-", "")

fun generateDeviceId(context: Context): String {
    return try {
        val androidId = android.provider.Settings.Secure.getString(
            context.contentResolver,
            android.provider.Settings.Secure.ANDROID_ID
        )
        val deviceStr = "${androidId}_${Build.MODEL}_${Build.SERIAL}".take(64)
        UUID.nameUUIDFromBytes(deviceStr.toByteArray()).toString()
    } catch (e: Exception) {
        UUID.randomUUID().toString()
    }
}

// ==================== Context Extensions ====================

fun Context.getAppVersion(): String {
    return try {
        val info = packageManager.getPackageInfo(packageName, 0)
        info.versionName ?: "1.0.0"
    } catch (e: Exception) {
        "1.0.0"
    }
}

// ==================== Flow Extensions ====================

fun <T> Flow<T>.logErrors(tag: String): Flow<T> = this.catch { e ->
    Timber.tag(tag).e(e, "Flow error")
}

// ==================== FPS Helpers ====================

/**
 * Returns true with a probability matching targetFps / maxFps.
 * Used for frame subsampling.
 */
fun shouldCapture(frameIndex: Long, targetFps: Int, sourceFps: Int): Boolean {
    if (targetFps >= sourceFps) return true
    val ratio = sourceFps.toDouble() / targetFps
    return (frameIndex % ratio.toLong()) == 0L
}
