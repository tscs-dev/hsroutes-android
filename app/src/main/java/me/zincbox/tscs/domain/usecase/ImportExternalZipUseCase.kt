package me.zincbox.tscs.domain.usecase

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.zincbox.tscs.core.storage.ExternalWorkspace
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.ZipInspectResult
import me.zincbox.tscs.core.storage.ZipInspectionCache
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.UUID
import javax.inject.Inject

/**
 * Imports an external ZIP file into the Hmmsim 2 (`hmmsimDir`) directory.
 *
 * Uses standard [ContentResolver] for streaming — no path guessing for
 * WeChat / QQ FileProviders (unlike the legacy app).
 *
 * Two-phase design supports overwrite confirmation:
 * 1. [copyAndValidate] — streams to temp, validates ZIP structure + Hmmsim pack.
 * 2. [commitImport] — atomically moves to target directory.
 */
class ImportExternalZipUseCase @Inject constructor(
    private val workspace: ExternalWorkspace,
    private val inspectionCache: ZipInspectionCache,
    private val inventoryManager: HmmsimInventoryManager,
) {
    sealed class ImportResult {
        data class Success(@Suppress("unused") val targetFile: File) : ImportResult()
        data class NeedOverwriteConfirm(val existingFileName: String) : ImportResult()
        data class InvalidZip(val reason: String) : ImportResult()
        data class Error(val message: String) : ImportResult()
    }

    /** File metadata resolved from the ContentResolver. */
    data class FileInfo(val displayName: String, val sizeBytes: Long)

    // Internal state between phases
    private var tempFile: File? = null
    private var resolvedFileName: String? = null

    /**
     * Resolves file metadata (name, size) from the URI.
     */
    suspend fun resolveFileInfo(uri: Uri, contentResolver: ContentResolver): FileInfo? =
        withContext(Dispatchers.IO) {
            try {
                var name = "import.zip"
                var size = -1L
                contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                        if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                    }
                }
                // Sanitize: strip path separators, ensure .zip suffix
                name = name.substringAfterLast('/').substringAfterLast('\\')
                if (!name.endsWith(".zip", ignoreCase = true)) name += ".zip"
                FileInfo(name, size)
            } catch (_: Exception) {
                null
            }
        }

    /**
     * Phase 1: Stream-copy from URI to temp, then validate.
     * Returns [ImportResult.NeedOverwriteConfirm] if the target file already exists.
     */
    suspend fun copyAndValidate(
        uri: Uri,
        contentResolver: ContentResolver,
        onProgress: (copied: Long, total: Long) -> Unit,
    ): ImportResult = withContext(Dispatchers.IO) {
        cleanup() // discard any previous temp

        val info = resolveFileInfo(uri, contentResolver)
            ?: return@withContext ImportResult.Error("Cannot read file info")
        val totalBytes = info.sizeBytes

        workspace.ensureDirectories()
        val partFile = File(workspace.getTempDir(), "import_${UUID.randomUUID()}.zip.part")
        tempFile = partFile
        resolvedFileName = info.displayName

        try {
            // Stream copy with PK magic check on first 4 bytes
            val inputStream = contentResolver.openInputStream(uri)
                ?: return@withContext ImportResult.Error("Cannot open URI")

            inputStream.use { input ->
                FileOutputStream(partFile).use { fos ->
                    val buffer = ByteArray(65536)
                    var copied = 0L
                    var headerChecked = false

                    while (true) {
                        ensureActive()
                        val n = input.read(buffer)
                        if (n <= 0) break

                        if (!headerChecked && copied == 0L && n >= 4) {
                            if (buffer[0] != 0x50.toByte() || buffer[1] != 0x4B.toByte() ||
                                buffer[2] != 0x03.toByte() || buffer[3] != 0x04.toByte()
                            ) {
                                partFile.delete()
                                tempFile = null
                                return@withContext ImportResult.InvalidZip("Not a valid ZIP file (PK header missing)")
                            }
                            headerChecked = true
                        }

                        fos.write(buffer, 0, n)
                        copied += n
                        onProgress(copied, totalBytes)
                    }
                    fos.fd.sync()
                }
            }

            // Binary EOCD verification
            if (!verifyEocd(partFile)) {
                partFile.delete()
                tempFile = null
                return@withContext ImportResult.InvalidZip("ZIP end-of-central-directory not found")
            }

            // Hmmsim pack validation via ZipInspectionCache
            when (val inspectResult = inspectionCache.getOrInspect(partFile)) {
                is ZipInspectResult.NonUtf8EntryNames -> {
                    partFile.delete()
                    tempFile = null
                    return@withContext ImportResult.InvalidZip("non_utf8")
                }
                is ZipInspectResult.Inspected -> {
                    if (!inspectResult.isValidHmmsimBvePack && !inspectResult.isValidHmmsim2NativePack) {
                        partFile.delete()
                        tempFile = null
                        return@withContext ImportResult.InvalidZip("not_hmmsim_pack")
                    }
                }
            }

            // Check if target file already exists
            val targetFile = File(workspace.getHmmsimDir(), info.displayName)
            if (targetFile.exists()) {
                return@withContext ImportResult.NeedOverwriteConfirm(info.displayName)
            }

            // No conflict — commit immediately
            commitInternal(overwrite = false)
        } catch (e: Exception) {
            partFile.delete()
            tempFile = null
            return@withContext ImportResult.Error(e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * Phase 2: Commit the import (atomic move to hmmsimDir).
     * @param overwrite If true, delete existing target file first.
     */
    suspend fun commitImport(overwrite: Boolean): ImportResult = withContext(Dispatchers.IO) {
        commitInternal(overwrite)
    }

    private suspend fun commitInternal(overwrite: Boolean): ImportResult {
        val partFile = tempFile ?: return ImportResult.Error("No pending import")
        val fileName = resolvedFileName ?: return ImportResult.Error("No pending import")

        if (!partFile.exists()) return ImportResult.Error("Temp file missing")

        val targetFile = File(workspace.getHmmsimDir(), fileName)
        if (overwrite && targetFile.exists()) {
            targetFile.delete()
        }
        if (targetFile.exists()) {
            return ImportResult.NeedOverwriteConfirm(fileName)
        }

        return try {
            workspace.moveAtomically(partFile, targetFile)
            tempFile = null
            resolvedFileName = null
            inventoryManager.refresh()
            ImportResult.Success(targetFile)
        } catch (e: Exception) {
            ImportResult.Error(e.message ?: "Move failed")
        }
    }

    /** Discard any in-flight temp file. */
    fun cleanup() {
        tempFile?.delete()
        tempFile = null
        resolvedFileName = null
    }

    private fun verifyEocd(file: File): Boolean {
        if (!file.exists() || file.length() < 22) return false
        RandomAccessFile(file, "r").use { raf ->
            val windowSize = minOf(file.length(), 65536L + 22L)
            val startPos = file.length() - windowSize
            raf.seek(startPos)
            val tail = ByteArray(windowSize.toInt())
            raf.readFully(tail)
            for (i in tail.size - 4 downTo 0) {
                if (tail[i] == 0x50.toByte() && tail[i + 1] == 0x4B.toByte() &&
                    tail[i + 2] == 0x05.toByte() && tail[i + 3] == 0x06.toByte()
                ) return true
            }
            return false
        }
    }
}
