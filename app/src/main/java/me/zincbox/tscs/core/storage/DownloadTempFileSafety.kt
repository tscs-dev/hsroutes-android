package me.zincbox.tscs.core.storage

import me.zincbox.tscs.core.log.AppLog
import java.io.File

private val safetyLog = AppLog.logger("DownloadTempFileSafety")

/**
 * Returns true when [path] canonically resolves to a file strictly inside
 * [downloadsDir]. Resolves symlinks and `..` before comparison.
 */
internal fun isPathInsideDownloadsDir(path: String, downloadsDir: File): Boolean =
    try {
        val root = downloadsDir.canonicalFile.toPath()
        val candidate = File(path).canonicalFile.toPath()
        candidate != root && candidate.startsWith(root)
    } catch (_: Exception) {
        false
    }

/**
 * Deletes [path] only if it canonically resolves to a file inside [downloadsDir].
 * Never creates directories or deletes paths outside the root.
 */
internal fun deleteDownloadTempFile(path: String, downloadsDir: File): Boolean {
    if (!isPathInsideDownloadsDir(path, downloadsDir)) {
        safetyLog.warn("Refusing to delete temp file outside downloads dir: {}", path)
        return false
    }
    val target = try {
        File(path).canonicalFile
    } catch (e: Exception) {
        safetyLog.warn("Failed to resolve temp file path: {}", path, e)
        return false
    }
    if (!target.exists()) return false
    if (!target.isFile) {
        safetyLog.warn("Refusing to delete non-file inside downloads dir: {}", target.absolutePath)
        return false
    }
    return try {
        target.delete()
    } catch (e: Exception) {
        safetyLog.warn("Failed to delete temp file: {}", target.absolutePath, e)
        false
    }
}
