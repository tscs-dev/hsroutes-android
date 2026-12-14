package me.zincbox.tscs.data.transfer

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.toUserFriendlyString
import me.zincbox.tscs.core.crypto.ChecksumSigner
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.database.DownloadTaskEntity
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.core.network.RedirectCookieJar
import me.zincbox.tscs.core.storage.FilenameCodec
import me.zincbox.tscs.core.storage.HmmsimInstaller
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.LegacyInstaller
import me.zincbox.tscs.core.storage.PlatformInstaller
import me.zincbox.tscs.data.repository.DownloadRepository
import me.zincbox.tscs.data.repository.TelemetryRepository
import me.zincbox.tscs.data.repository.UgcRepository
import me.zincbox.tscs.di.DownloadHttpClient
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.exp
import kotlin.math.roundToLong
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

/** Outcome of a single download-transfer attempt. */
sealed class TransferResult {
    data object Success : TransferResult()
    data class Failed(val message: String, val retryable: Boolean = true) : TransferResult()
    data object Paused : TransferResult()
}

/** HTTP error with retryable classification: 4xx = non-retryable, 5xx = retryable. */
internal class HttpStatusException(
    val code: Int,
    message: String,
    val retryable: Boolean = code in RETRYABLE_STATUS_CODES,
) : RuntimeException("HTTP $code: $message") {

    companion object {
        val RETRYABLE_STATUS_CODES: Set<Int> = setOf(
            408, 425, 429, 500, 502, 503, 504, 529
        )
    }
}

/**
 * Core streaming download engine.
 *
 * - Global concurrency limited to 2 via [Semaphore].
 * - Supports breakpoint resume (`Range` header with `206` / `200` / `416` handling).
 * - Applies DevSpec ban simulation for negative throttle values.
 * - Performs binary ZIP signature verification (PK magic + EOCD marker).
 * - Atomically deploys the verified pack via platform-specific [PlatformInstaller].
 * - Cleans up old-version standard packs for the same `(packId, platform)`.
 */
@Singleton
class PackTransferExecutor @Inject constructor(
    @ApplicationContext private val context: Context,
    @DownloadHttpClient private val httpClient: OkHttpClient,
    private val redirectCookieJar: RedirectCookieJar,
    private val downloadRepo: DownloadRepository,
    @HmmsimInstaller private val hmmsimInstaller: PlatformInstaller,
    @LegacyInstaller private val legacyInstaller: PlatformInstaller,
    private val inventoryManager: HmmsimInventoryManager,
    private val identityManager: DeviceIdentityManager,
    private val telemetryRepo: TelemetryRepository,
    private val ugcRepo: UgcRepository,
    private val notificationManager: DownloadNotificationManager,
    private val logger: AppLogger,
) {
    private val semaphore = Semaphore(permits = 2)
    private val initMutex = Mutex()
    @Volatile private var coldStartInitDone = false

    /**
     * Executes a download task identified by `(packId, platform)`.
     * Blocks on the semaphore until a slot is available. This method
     * is cancellation-aware and will return [TransferResult.Paused] if
     * the coroutine is cancelled or the task status is set to [DownloadStatus.PAUSED].
     */
    suspend fun execute(packId: String, platform: String): TransferResult {
        logger.debug(TAG, "[$packId] Waiting for semaphore...")
        semaphore.acquire()
        logger.debug(TAG, "[$packId] Semaphore acquired, starting")
        try {
            return doExecute(packId, platform)
        } finally {
            semaphore.release()
            logger.debug(TAG, "[$packId] Semaphore released")
        }
    }

    private suspend fun doExecute(packId: String, platform: String): TransferResult =
        withContext(Dispatchers.IO) {
            val task = downloadRepo.getByKey(packId, platform)
            if (task == null) {
                logger.warn(TAG, "[$packId] Task not found in database, aborting")
                return@withContext TransferResult.Failed("Task not found in database")
            }

            logger.debug(TAG, "[$packId] Task loaded: status=${task.status}, version=${task.targetVersion}, " +
                "installMode=${task.installMode}, downloaded=${task.downloadedBytes}/${task.totalBytes}, " +
                "url=${task.entryDownloadUrl}, etag=${task.etag ?: "null"}")

            // Lazy cold-start initialization (process may have been started by UIDT/WorkManager)
            if (!coldStartInitDone) {
                initMutex.withLock {
                    if (!coldStartInitDone) {
                        logger.info(TAG, "[$packId] Cold start detected, running identity + inventory init")
                        try {
                            identityManager.reconcileQuorum()
                            inventoryManager.refresh()
                        } catch (e: Exception) {
                            logger.warn(TAG, "[$packId] Cold start init failed: ${e.message}")
                        }
                        coldStartInitDone = true
                    }
                }
            }

            redirectCookieJar.clear()

            val notifId = notificationManager.notificationIdFor(packId, platform)
            val startTimeMs = System.currentTimeMillis()

            try {
                // ── Step 1: DevSpec ban simulation ────────────────────────
                if (task.throttleValue < 0) {
                    logger.debug(TAG, "[$packId] Throttle=${task.throttleValue}")
                    return@withContext simulateBan(task, notifId, startTimeMs)
                }

                // ── Step 2: Mark as RUNNING ──────────────────────────────
                logger.debug(TAG, "[$packId] Marking RUNNING")
                updateStatus(task, DownloadStatus.RUNNING)
                notificationManager.notify(notifId, notificationManager.buildProgressNotification(task))

                // ── Step 3: Breakpoint resume + HTTP streaming ───────────
                val partFile = File(task.tempFilePath)
                logger.debug(TAG, "[$packId] Starting HTTP streaming, partFile=${partFile.absolutePath}")
                val downloadResult = streamDownload(task, partFile, notifId)
                if (downloadResult != null) {
                    logger.debug(TAG, "[$packId] Stream returned early: $downloadResult")
                    return@withContext downloadResult
                }

                // ── Step 4: Binary ZIP signature verification ────────────
                val fileSize = partFile.length()
                logger.debug(TAG, "[$packId] Verifying ZIP signature, fileSize=${formatBytes(fileSize)}")
                updateStatus(task, DownloadStatus.VERIFYING)
                if (!verifyZipSignature(partFile)) {
                    logger.error(TAG, "[$packId] ZIP signature verification FAILED, deleting $fileSize bytes")
                    partFile.delete()
                    return@withContext fail(task, notifId, startTimeMs, context.getString(R.string.zip_signature_invalid))
                }
                logger.debug(TAG, "[$packId] ZIP signature OK")

                // ── Step 5: Atomic deployment to platform directory ──────
                val gamePlatform = GamePlatform.fromApiName(platform) ?: GamePlatform.HMMSIM
                val installer = installerFor(gamePlatform)
                val targetFileName = FilenameCodec.encodeBcsPack(packId, task.targetVersion)
                logger.debug(TAG, "[$packId] Installing as $targetFileName via ${gamePlatform.apiName} installer")
                installer.install(partFile, targetFileName)
                logger.debug(TAG, "[$packId] Install complete")

                // ── Step 6: Clean up old-version standard packs ──────────
                logger.debug(TAG, "[$packId] Cleaning up old versions")
                cleanupOldVersions(packId, gamePlatform)

                // ── Step 7: Refresh inventory ────────────────────────────
                logger.debug(TAG, "[$packId] Refreshing inventory")
                inventoryManager.refresh()

                // ── Step 8: Report success telemetry ─────────────────────
                val durationSec = (System.currentTimeMillis() - startTimeMs) / 1000
                val updatedTask = downloadRepo.getByKey(packId, platform) ?: task
                logger.debug(TAG, "[$packId] Reporting telemetry, duration=${durationSec}s, " +
                    "downloaded=${formatBytes(updatedTask.downloadedBytes)}")
                telemetryRepo.reportDownload(
                    status = "COMPLETE",
                    pkgVsId = "${packId}_${task.targetVersion}",
                    url = task.entryDownloadUrl,
                    duration = durationSec,
                    downloaded = updatedTask.downloadedBytes,
                    total = updatedTask.totalBytes,
                )
                ugcRepo.reportDownload(packId, task.targetVersion, task.authorEmail)

                // ── Step 9: Mark COMPLETED and clean up DB row ───────────
                downloadRepo.deleteByKey(packId, platform)
                notificationManager.notify(notifId, notificationManager.buildCompletedNotification(task))
                logger.info(TAG, "Download complete: $packId ($platform) v${task.targetVersion} " +
                    "in ${durationSec}s, ${formatBytes(updatedTask.downloadedBytes)}")
                TransferResult.Success
            } catch (e: Exception) {
                if (!coroutineContext.isActive) {
                    logger.info(TAG, "[$packId] Coroutine cancelled (user pause or system stop), marking PAUSED")
                    updateStatus(task, DownloadStatus.PAUSED)
                    notificationManager.cancel(notifId)
                    return@withContext TransferResult.Paused
                }
                val retryable = e !is HttpStatusException || e.retryable
                logger.error(TAG, "[$packId] Uncaught exception: ${e::class.simpleName}: ${e.message} [retryable=$retryable]")
                fail(task, notifId, startTimeMs, e.toUserFriendlyString(), retryable)
            }
        }

    // ── DevSpec ban simulation ─────────────────────────────────────

    private suspend fun simulateBan(
        task: DownloadTaskEntity,
        notifId: Int,
        startTimeMs: Long,
    ): TransferResult {
        updateStatus(task, DownloadStatus.RUNNING)
        notificationManager.notify(notifId, notificationManager.buildProgressNotification(task))
        delay(Random.nextLong(5000, 10001).milliseconds)
        return fail(task, notifId, startTimeMs, "Connection reset by peer")
    }

    // ── HTTP streaming with breakpoint resume ─────────────────────

    /**
     * Streams the download to the `.part` file. Returns `null` on success,
     * or a [TransferResult] on failure / pause.
     */
    private suspend fun streamDownload(
        task: DownloadTaskEntity,
        partFile: File,
        notifId: Int,
    ): TransferResult? {
        partFile.parentFile?.mkdirs()

        var existingBytes = if (partFile.exists()) partFile.length() else 0L
        logger.debug(TAG, "[${task.packId}] Existing .part size: ${formatBytes(existingBytes)}, " +
            "partFile exists=${partFile.exists()}")

        val request = buildDownloadRequest(task, existingBytes)
        logger.debug(TAG, "[${task.packId}] HTTP request: ${request.method} ${request.url}, " +
            "Range=${request.header("Range") ?: "none"}, " +
            "If-Range=${request.header("If-Range") ?: "none"}")

        val response = try {
            httpClient.newCall(request).execute()
        } catch (e: Exception) {
            logger.error(TAG, "[${task.packId}] HTTP call failed: ${e::class.simpleName}: ${e.message}")
            throw RuntimeException("HTTP request failed: ${e.message}", e)
        }

        response.use { resp ->
            val respEtag = resp.header("ETag")
            val contentRange = resp.header("Content-Range")
            val contentLength = resp.header("Content-Length")
            val acceptRanges = resp.header("Accept-Ranges")
            logger.debug(TAG, "[${task.packId}] HTTP ${resp.code} ${resp.message}, " +
                "Content-Length=$contentLength, Content-Range=$contentRange, " +
                "Accept-Ranges=$acceptRanges, ETag=$respEtag, " +
                "redirectedUrl=${resp.request.url}")

            // Save ETag for future conditional resume (RFC 7233 §3.2)
            if (respEtag != null) {
                downloadRepo.updateEtag(task.packId, task.platform, respEtag)
                logger.debug(TAG, "[${task.packId}] Saved ETag: $respEtag")
            }

            when (resp.code) {
                206 -> {
                    logger.debug(TAG, "[${task.packId}] 206 Partial Content: resuming from ${formatBytes(existingBytes)}")
                }
                200 -> {
                    if (existingBytes > 0L) {
                        logger.info(TAG, "[${task.packId}] 200 OK: server ignored Range, " +
                            "discarding ${formatBytes(existingBytes)} existing data")
                    } else {
                        logger.debug(TAG, "[${task.packId}] 200 OK: fresh download")
                    }
                    existingBytes = 0L
                    if (partFile.exists()) partFile.delete()
                }
                416 -> {
                    logger.warn(TAG, "[${task.packId}] 416 Range Not Satisfiable: deleting .part " +
                        "(${formatBytes(partFile.length())}), retrying from scratch")
                    partFile.delete()
                    val retryRequest = buildDownloadRequest(task, 0L)
                    val retryResponse = httpClient.newCall(retryRequest).execute()
                    logger.debug(TAG, "[${task.packId}] Retry response: HTTP ${retryResponse.code}")
                    return retryResponse.use {
                        streamResponseToFile(task, it, partFile, 0L, notifId)
                    }
                }
                else -> {
                    throw HttpStatusException(resp.code, resp.message)
                }
            }

            return streamResponseToFile(task, resp, partFile, existingBytes, notifId)
        }
    }

    /**
     * Writes the response body to `partFile` with progress tracking.
     * Returns `null` on success, or a [TransferResult] on pause/failure.
     */
    private suspend fun streamResponseToFile(
        task: DownloadTaskEntity,
        response: okhttp3.Response,
        partFile: File,
        existingBytes: Long,
        notifId: Int,
    ): TransferResult? {
        val body = response.body
        val contentLength = body.contentLength()
        val totalBytes = if (contentLength > 0) existingBytes + contentLength else 0L
        val streamStartMs = System.currentTimeMillis()

        logger.debug(TAG, "[${task.packId}] Stream start: contentLength=${formatBytes(contentLength)}, " +
            "existingBytes=${formatBytes(existingBytes)}, totalBytes=${formatBytes(totalBytes)}, " +
            "append=${existingBytes > 0}")

        // Update total in DB if newly known
        if (totalBytes > 0 && task.totalBytes != totalBytes) {
            logger.debug(TAG, "[${task.packId}] Updating totalBytes in DB: ${formatBytes(task.totalBytes)} -> ${formatBytes(totalBytes)}")
            downloadRepo.updateProgress(task.packId, task.platform, DownloadStatus.RUNNING, existingBytes, totalBytes, 0L)
        }

        val buffer = ByteArray(8192)
        var downloaded = existingBytes
        var lastProgressUpdateMs = 0L
        var windowStartMs = System.currentTimeMillis()
        var windowStartBytes = downloaded
        var emaSpeed = 0.0
        var emaInitialized = false

        body.byteStream().use { input ->
            FileOutputStream(partFile, existingBytes > 0).use { fos ->
                while (currentCoroutineContext().isActive) {
                    val bytesRead = input.read(buffer)
                    if (bytesRead == -1) break
                    fos.write(buffer, 0, bytesRead)
                    downloaded += bytesRead

                    // Rate-limited progress updates (every 250ms)
                    val now = System.currentTimeMillis()
                    if (now - lastProgressUpdateMs >= PROGRESS_INTERVAL_MS) {
                        val windowDurationMs = now - windowStartMs
                        val instantSpeed = if (windowDurationMs > 0) {
                            (downloaded - windowStartBytes) * 1000.0 / windowDurationMs
                        } else 0.0

                        emaSpeed = if (!emaInitialized) {
                            emaInitialized = true
                            instantSpeed
                        } else {
                            val alpha = 1.0 - exp(-windowDurationMs / PROGRESS_EMA_TAU_MS)
                            alpha * instantSpeed + (1.0 - alpha) * emaSpeed
                        }

                        val speed = emaSpeed.roundToLong().coerceAtLeast(0L)

                        downloadRepo.updateProgress(
                            task.packId, task.platform,
                            DownloadStatus.RUNNING, downloaded, totalBytes, speed,
                        )
                        val progressTask = task.copy(
                            downloadedBytes = downloaded,
                            totalBytes = totalBytes,
                            speedBytesPerSec = speed,
                        )
                        notificationManager.notify(notifId, notificationManager.buildProgressNotification(progressTask))

                        lastProgressUpdateMs = now
                        windowStartMs = now
                        windowStartBytes = downloaded
                    }
                }

                fos.fd.sync()
            }
        }

        val streamDurationSec = (System.currentTimeMillis() - streamStartMs) / 1000

        if (!currentCoroutineContext().isActive) {
            logger.info(TAG, "[${task.packId}] Stream interrupted (coroutine cancelled) after ${streamDurationSec}s, " +
                "downloaded=${formatBytes(downloaded)}, pausing")
            updateStatus(task, DownloadStatus.PAUSED)
            notificationManager.cancel(notifId)
            return TransferResult.Paused
        }

        logger.debug(TAG, "[${task.packId}] Stream complete in ${streamDurationSec}s, " +
            "totalWritten=${formatBytes(downloaded)}, fileSize=${formatBytes(partFile.length())}")

        // Final progress update
        downloadRepo.updateProgress(task.packId, task.platform, DownloadStatus.RUNNING, downloaded, totalBytes, 0L)
        return null // success
    }

    private fun buildDownloadRequest(task: DownloadTaskEntity, existingBytes: Long): Request {
        val uuid = identityManager.currentUuid.value
        val builder = Request.Builder().url(task.entryDownloadUrl)

        // Per-download checksum (Scene B)
        builder.header("X-BCS-CHECKSUM", ChecksumSigner.signDownload(
            task.packId, task.authorEmail, uuid,
        ))

        // Cookie from WebView interception (source selection / guided download)
        if (!task.cookie.isNullOrBlank()) {
            builder.header("Cookie", task.cookie)
        }

        // Custom referer if specified by the pack
        if (task.referer.isNotBlank()) {
            builder.header("Referer", task.referer)
        }

        // User-Agent override from WebView interception
        if (!task.userAgentOverride.isNullOrBlank()) {
            builder.header("User-Agent", task.userAgentOverride)
        }

        // Throttle header
        if (task.throttleValue > 0) {
            builder.header("X-BCS-Throttle", task.throttleValue.toString())
        }

        // Range + If-Range for conditional resume (RFC 7233 §3.2)
        if (existingBytes > 0) {
            builder.header("Range", "bytes=$existingBytes-")
            if (!task.etag.isNullOrBlank()) {
                builder.header("If-Range", task.etag)
            }
        }

        return builder.build()
    }

    // ── Binary ZIP signature verification ─────────────────────────

    /**
     * Validates the downloaded file is a genuine ZIP:
     * 1. File size >= 22 bytes (minimum ZIP with empty EOCD)
     * 2. First 4 bytes == `PK\x03\x04` (local file header magic)
     * 3. End-of-central-directory signature `PK\x05\x06` found within
     *    the last 66KB (65536 + 22 bytes for comment).
     */
    internal fun verifyZipSignature(file: File): Boolean {
        if (!file.exists() || file.length() < 22) {
            logger.debug(TAG, "ZIP verify: file missing or too small (${file.length()} bytes)")
            return false
        }

        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(4)
            raf.seek(0)
            if (raf.read(header) != 4) return false
            if (header[0] != 0x50.toByte() || header[1] != 0x4B.toByte() ||
                header[2] != 0x03.toByte() || header[3] != 0x04.toByte()
            ) {
                logger.debug(TAG, "ZIP verify: PK header mismatch at offset 0: " +
                    "got 0x${header.joinToString("") { "%02X".format(it) }}")
                return false
            }

            val searchWindowSize = minOf(file.length(), EOCD_SEARCH_WINDOW)
            val startPos = file.length() - searchWindowSize
            raf.seek(startPos)
            val tail = ByteArray(searchWindowSize.toInt())
            raf.readFully(tail)

            for (i in tail.size - 4 downTo 0) {
                if (tail[i] == 0x50.toByte() && tail[i + 1] == 0x4B.toByte() &&
                    tail[i + 2] == 0x05.toByte() && tail[i + 3] == 0x06.toByte()
                ) {
                    logger.debug(TAG, "ZIP verify: EOCD found at offset ${startPos + i}, " +
                        "fileSize=${formatBytes(file.length())}")
                    return true
                }
            }

            logger.debug(TAG, "ZIP verify: EOCD not found in last ${formatBytes(searchWindowSize)}")
            return false
        }
    }

    // ── Old version cleanup ───────────────────────────────────────

    private fun cleanupOldVersions(packId: String, platform: GamePlatform) {
        val inventory = inventoryManager.inventory.value
        val key = me.zincbox.tscs.domain.model.PackPlatformKey(packId, platform)
        val existingFiles = inventory.bcsGrouped[key] ?: return

        // Keep only the freshly installed version (which hasn't been scanned yet).
        // Delete all pre-existing standard pack files for this (packId, platform).
        for ((file) in existingFiles) {
            try {
                file.delete()
                logger.info(TAG, "Cleaned up old version: ${file.name}")
            } catch (e: Exception) {
                logger.warn(TAG, "Failed to delete old file ${file.name}: ${e.message}")
            }
        }
    }

    // ── Helpers ────────────────────────────────────────────────────

    private fun installerFor(platform: GamePlatform): PlatformInstaller = when (platform) {
        GamePlatform.HMMSIM -> hmmsimInstaller
        GamePlatform.HMMSIM_LEGACY -> legacyInstaller
    }

    private suspend fun updateStatus(task: DownloadTaskEntity, status: DownloadStatus) {
        downloadRepo.update(task.copy(status = status, updatedAtMillis = System.currentTimeMillis()))
    }

    private suspend fun fail(
        task: DownloadTaskEntity,
        notifId: Int,
        startTimeMs: Long,
        message: String,
        retryable: Boolean = true,
    ): TransferResult.Failed {
        val durationSec = (System.currentTimeMillis() - startTimeMs) / 1000
        downloadRepo.update(task.copy(
            status = DownloadStatus.FAILED,
            errorMessage = message,
            retryable = retryable,
            updatedAtMillis = System.currentTimeMillis(),
        ))
        notificationManager.notify(notifId, notificationManager.buildFailedNotification(
            task.copy(errorMessage = message),
        ))
        telemetryRepo.reportDownload(
            status = "ERROR",
            pkgVsId = "${task.packId}_${task.targetVersion}",
            url = task.entryDownloadUrl,
            duration = durationSec,
            downloaded = task.downloadedBytes,
            total = task.totalBytes,
            extra = message,
        )
        logger.error(TAG, "Download failed: ${task.packId} (${task.platform}): $message [retryable=$retryable]")
        return TransferResult.Failed(message, retryable)
    }

    companion object {
        private const val TAG = "TransferExecutor"
        private const val PROGRESS_INTERVAL_MS = 500L
        private const val PROGRESS_EMA_TAU_MS = 3000.0
        private const val EOCD_SEARCH_WINDOW = 65536L + 22L

        private fun formatBytes(bytes: Long): String = when {
            bytes < 0 -> "${bytes}B"
            bytes < 1024 -> "${bytes}B"
            bytes < 1024 * 1024 -> "%.1fKB".format(bytes / 1024.0)
            bytes < 1024 * 1024 * 1024 -> "%.2fMB".format(bytes / (1024.0 * 1024))
            else -> "%.2fGB".format(bytes / (1024.0 * 1024 * 1024))
        }
    }
}
