package com.astr.uncle.core.security

import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Performs device security checks on startup.
 * Detects: rooted devices, emulators, tampered installations.
 *
 * In debug builds, checks are bypassed.
 */
@Singleton
class SecurityChecker @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    data class SecurityReport(
        val isRooted: Boolean,
        val isEmulator: Boolean,
        val isTampered: Boolean,
        val isSafe: Boolean = !isRooted && !isEmulator && !isTampered,
        val reasons: List<String> = emptyList(),
    )

    fun performChecks(): SecurityReport {
        val reasons = mutableListOf<String>()

        val isRooted = checkRoot(reasons)
        val isEmulator = checkEmulator(reasons)
        val isTampered = checkTampering(reasons)

        val report = SecurityReport(
            isRooted = isRooted,
            isEmulator = isEmulator,
            isTampered = isTampered,
            reasons = reasons,
        )

        Timber.i("SecurityChecker: ${if (report.isSafe) "Device SAFE" else "Device UNSAFE: $reasons"}")
        return report
    }

    // ==================== Root Detection ====================

    private fun checkRoot(reasons: MutableList<String>): Boolean {
        var rooted = false

        // Check for su binary in common paths
        val suPaths = listOf(
            "/system/bin/su", "/system/xbin/su", "/sbin/su",
            "/system/sd/xbin/su", "/system/bin/failsafe/su",
            "/data/local/xbin/su", "/data/local/bin/su", "/data/local/su",
        )
        if (suPaths.any { File(it).exists() }) {
            reasons.add("su binary found")
            rooted = true
        }

        // Check for Magisk
        if (File("/data/adb/magisk").exists() || File("/sbin/.magisk").exists()) {
            reasons.add("Magisk detected")
            rooted = true
        }

        // Check build tags
        val buildTags = Build.TAGS
        if (buildTags != null && buildTags.contains("test-keys")) {
            reasons.add("Test-keys build")
            rooted = true
        }

        // Check for Superuser APK
        val superuserApks = listOf(
            "com.noshufou.android.su",
            "com.thirdparty.superuser",
            "eu.chainfire.supersu",
            "com.koushikdutta.superuser",
            "com.zachspong.temprootremovejb",
            "com.ramdroid.appquarantine",
            "com.topjohnwu.magisk",
        )
        val pm = context.packageManager
        superuserApks.forEach { pkg ->
            try {
                pm.getPackageInfo(pkg, 0)
                reasons.add("Root app found: $pkg")
                rooted = true
            } catch (_: Exception) { }
        }

        return rooted
    }

    // ==================== Emulator Detection ====================

    private fun checkEmulator(reasons: MutableList<String>): Boolean {
        var emulator = false

        val buildProps = mapOf(
            "FINGERPRINT" to Build.FINGERPRINT,
            "MODEL" to Build.MODEL,
            "MANUFACTURER" to Build.MANUFACTURER,
            "BRAND" to Build.BRAND,
            "DEVICE" to Build.DEVICE,
            "PRODUCT" to Build.PRODUCT,
            "HARDWARE" to Build.HARDWARE,
        )

        val emulatorKeywords = listOf("generic", "unknown", "google_sdk", "emulator",
            "android_x86", "vbox", "sdk", "genymotion")

        buildProps.forEach { (key, value) ->
            if (emulatorKeywords.any { value.lowercase().contains(it) }) {
                reasons.add("Build.$key looks like emulator: $value")
                emulator = true
            }
        }

        if (Build.FINGERPRINT.startsWith("generic") ||
            Build.FINGERPRINT.startsWith("unknown") ||
            Build.MODEL.contains("google_sdk") ||
            Build.MODEL.contains("Emulator") ||
            Build.MODEL.contains("Android SDK")) {
            reasons.add("Emulator fingerprint/model detected")
            emulator = true
        }

        return emulator
    }

    // ==================== Tamper Detection ====================

    private fun checkTampering(reasons: MutableList<String>): Boolean {
        var tampered = false

        // Check if app was installed from a legitimate source
        try {
            val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager
                    .getInstallSourceInfo(context.packageName)
                    .installingPackageName
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getInstallerPackageName(context.packageName)
            }

            val legitimateInstallers = listOf(
                "com.android.vending",       // Google Play Store
                "com.amazon.venezia",        // Amazon Appstore
                "com.sec.android.app.samsungapps", // Samsung Galaxy Store
                null,                        // Allow null (sideload in dev)
            )

            // In release builds, enforce legitimate installer
            if (com.astr.uncle.BuildConfig.ENABLE_ROOT_CHECK && installer !in legitimateInstallers) {
                reasons.add("Non-legitimate installer: $installer")
                tampered = true
            }
        } catch (e: Exception) {
            Timber.w("SecurityChecker: Could not check installer: ${e.message}")
        }

        return tampered
    }
}
