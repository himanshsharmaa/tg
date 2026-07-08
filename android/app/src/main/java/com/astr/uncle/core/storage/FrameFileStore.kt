package com.astr.uncle.core.storage

import android.content.Context
import com.astr.uncle.core.utils.Constants
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles file-system storage of buffered JPEG frames.
 * Never stores image blobs in Room — only file paths.
 */
@Singleton
class FrameFileStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val framesDir: File by lazy {
        File(context.filesDir, Constants.FRAMES_DIR_NAME).also { it.mkdirs() }
    }

    val evidenceDir: File by lazy {
        File(context.filesDir, Constants.EVIDENCE_DIR_NAME).also { it.mkdirs() }
    }

    // ==================== Frame Files ====================

    /**
     * Saves a JPEG byte array to disk.
     * @return Absolute file path on success, null on failure
     */
    fun saveFrame(frameId: String, jpegBytes: ByteArray): String? {
        return try {
            val file = File(framesDir, "$frameId.jpg")
            file.writeBytes(jpegBytes)
            file.absolutePath
        } catch (e: Exception) {
            Timber.e(e, "FrameFileStore: Failed to save frame $frameId")
            null
        }
    }

    fun readFrame(filePath: String): ByteArray? {
        return try {
            File(filePath).takeIf { it.exists() }?.readBytes()
        } catch (e: Exception) {
            Timber.e(e, "FrameFileStore: Failed to read frame $filePath")
            null
        }
    }

    fun deleteFrame(filePath: String): Boolean {
        return try {
            File(filePath).delete()
        } catch (e: Exception) {
            Timber.e(e, "FrameFileStore: Failed to delete frame $filePath")
            false
        }
    }

    fun deleteFrames(filePaths: List<String>): Int {
        var deleted = 0
        filePaths.forEach { path ->
            if (deleteFrame(path)) deleted++
        }
        return deleted
    }

    // ==================== Evidence Files ====================

    fun saveEvidence(evidenceId: String, jpegBytes: ByteArray): String? {
        return try {
            val file = File(evidenceDir, "$evidenceId.jpg")
            file.writeBytes(jpegBytes)
            file.absolutePath
        } catch (e: Exception) {
            Timber.e(e, "FrameFileStore: Failed to save evidence $evidenceId")
            null
        }
    }

    fun readEvidence(filePath: String): ByteArray? {
        return try {
            File(filePath).takeIf { it.exists() }?.readBytes()
        } catch (e: Exception) {
            Timber.e(e, "FrameFileStore: Failed to read evidence $filePath")
            null
        }
    }

    // ==================== Storage Info ====================

    fun getFramesDirSizeBytes(): Long {
        return framesDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun getEvidenceDirSizeBytes(): Long {
        return evidenceDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun getTotalUsedBytes(): Long = getFramesDirSizeBytes() + getEvidenceDirSizeBytes()

    fun getAllFrameFiles(): List<File> {
        return framesDir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() }
            ?: emptyList()
    }

    fun getOldestFrameFiles(count: Int): List<File> {
        return getAllFrameFiles().take(count)
    }

    fun clearAllFrames() {
        framesDir.listFiles()?.forEach { it.delete() }
        Timber.i("FrameFileStore: All frames deleted")
    }
}
