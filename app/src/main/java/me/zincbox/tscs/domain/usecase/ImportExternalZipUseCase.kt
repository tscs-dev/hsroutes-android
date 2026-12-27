package me.zincbox.tscs.domain.usecase

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.storage.ExternalWorkspace
import me.zincbox.tscs.core.storage.FilenameCodec
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.ZipInspectResult
import me.zincbox.tscs.core.storage.ZipInspectionCache
import me.zincbox.tscs.data.telemetry.RemovalReason
import me.zincbox.tscs.data.telemetry.Telemetry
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
 * 2. [commitImport] — clears an existing target, then moves the pending temp file into place.
 */
class ImportExternalZipUseCase @Inject constructor(
    private val workspace: ExternalWorkspace,
    private val inspectionCache: ZipInspectionCache,
    private val inventoryManager: HmmsimInventoryManager,
    private val telemetry: Telemetry,
) {
    private val log = AppLog.logger<ImportExternalZipUseCase>()

    data class PendingImport(val partFile: File, val fileName: String)

    sealed class ImportResult {
        data class Success(@Suppress("unused") val targetFile: File) : ImportResult()
        data class NeedOverwriteConfirm(
            val existingFileName: String,
            val pending: PendingImport,
        ) : ImportResult()
        data class InvalidZip(val reason: String) : ImportResult()
        data class Error(val message: String) : ImportResult()
    }

    /** File metadata resolved from the ContentResolver. */
    data class FileInfo(val displayName: String, val sizeBytes: Long)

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
                // Imported ZIPs are user-visible assets. Do not let a BCS/BCT-style
                // zero-width envelope survive as an imported filename.
                name = FilenameCodec.sanitizeImportedFileName(name)
                FileInfo(name, size)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.warn("Cannot resolve import file info for uri={}", uri, e)
                null
            }
        }

    /**
     * Phase 1: Stream-copy from URI to a session-local temp file, then validate.
     * Returns [ImportResult.NeedOverwriteConfirm] if the target file already exists.
     */
    suspend fun copyAndValidate(
        uri: Uri,
        contentResolver: ContentResolver,
        onProgress: (copied: Long, total: Long) -> Unit,
    ): ImportResult = withContext(Dispatchers.IO) {
        val info = resolveFileInfo(uri, contentResolver)
        if (info == null) {
            log.warn("Import rejected: cannot read file info for uri={}", uri)
            return@withContext ImportResult.Error("Cannot read file info")
        }
        val totalBytes = info.sizeBytes
        log.info("Import started: {} (declared {} bytes)", info.displayName, totalBytes)

        val partFile = File(workspace.getTempDir(), "import_${UUID.randomUUID()}.zip.part")
        var keepPart = false

        try {
            workspace.ensureDirectories()
            // Stream copy with PK magic check on first 4 bytes
            val inputStream = contentResolver.openInputStream(uri)
            if (inputStream == null) {
                log.warn("Import rejected: cannot open input stream for {} ({})", info.displayName, uri)
                return@withContext ImportResult.Error("Cannot open URI")
            }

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
                                val firstBytes = (0 until 4).joinToString("") {
                                    "%02X".format(buffer[it].toInt() and 0xFF)
                                }
                                log.warn(
                                    "Import rejected: PK header mismatch for {} ({}): declaredSize={}, firstBytes={}",
                                    info.displayName, uri, totalBytes, firstBytes,
                                )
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
            ensureActive()

            // Binary EOCD verification
            if (!verifyEocd(partFile)) {
                log.warn(
                    "Import rejected: EOCD not found for {} ({}), copiedBytes={}",
                    info.displayName, uri, partFile.length(),
                )
                return@withContext ImportResult.InvalidZip("ZIP end-of-central-directory not found")
            }
            ensureActive()

            // Hmmsim pack validation via ZipInspectionCache
            when (val inspectResult = inspectionCache.getOrInspect(partFile)) {
                is ZipInspectResult.NonUtf8EntryNames -> {
                    log.warn(
                        "Import rejected: non-UTF8 entry names in {} ({}), size={}",
                        info.displayName, uri, partFile.length(),
                    )
                    return@withContext ImportResult.InvalidZip("non_utf8")
                }
                is ZipInspectResult.Inspected -> {
                    if (!inspectResult.isValidHmmsimBvePack && !inspectResult.isValidHmmsim2NativePack) {
                        log.warn(
                            "Import rejected: not a Hmmsim pack: {} ({}), size={}, validBve={}, validHmmsim2Native={}",
                            info.displayName, uri, partFile.length(),
                            inspectResult.isValidHmmsimBvePack, inspectResult.isValidHmmsim2NativePack,
                        )
                        return@withContext ImportResult.InvalidZip("not_hmmsim_pack")
                    }
                }
            }
            ensureActive()

            // Check if target file already exists
            val pending = PendingImport(partFile, info.displayName)
            val targetFile = File(workspace.getHmmsimDir(), info.displayName)
            if (targetFile.exists()) {
                log.info("Import needs overwrite confirm: {}", info.displayName)
                keepPart = true
                return@withContext ImportResult.NeedOverwriteConfirm(info.displayName, pending)
            }

            // No conflict — commit immediately
            val result = commitPending(pending, overwrite = false)
            if (result is ImportResult.NeedOverwriteConfirm) {
                keepPart = true
                return@withContext result
            }
            return@withContext result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.error("Import failed for {} ({})", info.displayName, uri, e)
            return@withContext ImportResult.Error(e.message ?: e.javaClass.simpleName)
        } finally {
            if (!keepPart) partFile.delete()
        }
    }

    /**
     * Phase 2: Commit the import. Existing target entries are cleared before the move
     * (break-before-make) to avoid normalized-filename aliasing in external storage.
     */
    suspend fun commitImport(pending: PendingImport, overwrite: Boolean): ImportResult =
        withContext(Dispatchers.IO) {
            ensureActive()
            commitPending(pending, overwrite)
        }

    private suspend fun commitPending(pending: PendingImport, overwrite: Boolean): ImportResult {
        val partFile = pending.partFile
        val fileName = pending.fileName
        if (!partFile.exists()) {
            log.warn("Import commit failed: temp file missing for {}", fileName)
            return ImportResult.Error("Temp file missing")
        }

        val targetFile = File(workspace.getHmmsimDir(), fileName)
        val targetExists = targetFile.exists()
        if (targetExists && !overwrite) {
            return ImportResult.NeedOverwriteConfirm(fileName, pending)
        }
        val previouslyParsed = if (targetExists) {
            FilenameCodec.parse(targetFile, GamePlatform.HMMSIM)
        } else {
            null
        }

        currentCoroutineContext().ensureActive()
        return try {
            withContext(NonCancellable) {
                workspace.moveAtomically(partFile, targetFile)
                inventoryManager.refresh()
                if (previouslyParsed != null) {
                    telemetry.recordFilesRemoved(listOf(previouslyParsed), RemovalReason.OTHER)
                }
            }
            log.info("Import committed -> {} ({} bytes)", targetFile.absolutePath, targetFile.length())
            ImportResult.Success(targetFile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.error("Import commit failed: {} -> {}", fileName, targetFile.absolutePath, e)
            ImportResult.Error(e.message ?: "Move failed")
        }
    }

    /** Discard a session's temp file if present. */
    fun cleanup(pending: PendingImport?) {
        pending?.partFile?.delete()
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
