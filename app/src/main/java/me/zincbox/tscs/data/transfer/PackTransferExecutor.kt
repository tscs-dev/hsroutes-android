package me.zincbox.tscs.data.transfer

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.extractTextFromHtml
import me.zincbox.tscs.core.common.toUserFriendlyString
import me.zincbox.tscs.core.crypto.ChecksumSigner
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.database.DownloadTaskEntity
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.core.network.RedirectCookieJar
import me.zincbox.tscs.core.storage.ExternalWorkspace
import me.zincbox.tscs.core.storage.FilenameCodec
import me.zincbox.tscs.core.storage.HmmsimInstaller
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.LegacyInstaller
import me.zincbox.tscs.core.storage.ParsedLocalFile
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
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.exp
import kotlin.math.roundToLong
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

/** Outcome of a single download-transfer attempt. */
sealed class TransferResult {
    data object Success : TransferResult()
    data class Failed(val message: String, @Suppress("unused") val retryable: Boolean = true) : TransferResult()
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
 * - Per-key [Mutex] ensures at most one execution per `(packId, platform)` at a time.
 *   Global concurrency is controlled at the scheduler level ([DownloadScheduler]).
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
    private val downloadRepo: DownloadRepository,
    @HmmsimInstaller private val hmmsimInstaller: PlatformInstaller,
    @LegacyInstaller private val legacyInstaller: PlatformInstaller,
    private val workspace: ExternalWorkspace,
    private val inventoryManager: HmmsimInventoryManager,
    private val identityManager: DeviceIdentityManager,
    private val telemetryRepo: TelemetryRepository,
    private val ugcRepo: UgcRepository,
    private val notificationManager: DownloadNotificationManager,
    private val logger: AppLogger,
) {
    private val log = AppLog.logger<PackTransferExecutor>()
    private val executionLocks = ConcurrentHashMap<String, Mutex>()

    /**
     * Executes a download task identified by `(packId, platform)`.
     *
     * A per-key [Mutex] prevents concurrent access to the same `.part` file
     * when WorkManager REPLACE races with an in-flight execution.
     * [workerUuid] is written into the DB to guard against stale workers
     * overwriting a newer execution's state.
     */
    suspend fun execute(packId: String, platform: String, workerUuid: String): TransferResult {
        val key = "$packId:$platform"
        val mutex = executionLocks.getOrPut(key) { Mutex() }
        logger.debug(TAG, "[$packId] Acquiring execution lock...")
        return mutex.withLock {
            logger.debug(TAG, "[$packId] Lock acquired, starting")
            doExecute(packId, platform, workerUuid)
        }
    }

    private suspend fun doExecute(
        packId: String,
        platform: String,
        workerUuid: String,
    ): TransferResult =
        withContext(Dispatchers.IO) {
            val task = downloadRepo.getByKey(packId, platform)
            if (task == null) {
                logger.warn(TAG, "[$packId] Task not found in database, aborting")
                return@withContext TransferResult.Failed("Task not found in database")
            }

            logger.debug(TAG, "[$packId] Task loaded: status=${task.status}, version=${task.targetVersion}, " +
                "installMode=${task.installMode}, downloaded=${task.downloadedBytes}/${task.totalBytes}, " +
                "url=${task.entryDownloadUrl}, etag=${task.etag ?: "null"}")

            // Per-execution isolated CookieJar (avoids cross-task cookie pollution)
            val client = httpClient.newBuilder().cookieJar(RedirectCookieJar()).build()

            val notifId = notificationManager.notificationIdFor(packId, platform)
            val startTimeMs = System.currentTimeMillis()

            try {
                // ── Step 1: DevSpec ban simulation ────────────────────────
                if (task.throttleValue < 0) {
                    logger.debug(TAG, "[$packId] Throttle=${task.throttleValue}")
                    return@withContext simulateBan(task, workerUuid, notifId, startTimeMs)
                }

                // ── Step 2: Conditional claim RUNNING ────────────────────
                val claimed = downloadRepo.claimRunning(packId, platform, workerUuid)
                if (!claimed) {
                    logger.info(TAG, "[$packId] Claim failed (task was paused/cancelled), exiting quietly")
                    return@withContext TransferResult.Paused
                }
                logger.debug(TAG, "[$packId] Marked RUNNING")
                notificationManager.cancelResult(packId, platform)
                notificationManager.notify(notifId, notificationManager.buildProgressNotification(task))

                // ── Step 2.5: Disk space pre-check ───────────────────────
                val partFile = File(task.tempFilePath)
                if (task.totalBytes > 0) {
                    val alreadyDownloaded = if (partFile.exists()) partFile.length() else 0L
                    val needed = (task.totalBytes - alreadyDownloaded).coerceAtLeast(0L) + SPACE_BUFFER_BYTES
                    partFile.parentFile?.mkdirs()
                    val stat = android.os.StatFs(partFile.parentFile!!.absolutePath)
                    val available = stat.availableBytes
                    if (available < needed) {
                        logger.warn(TAG, "[$packId] Insufficient disk space: need ${formatBytes(needed)}, " +
                            "available ${formatBytes(available)}")
                        return@withContext fail(
                            packId, platform, workerUuid, startTimeMs,
                            context.getString(R.string.transfer_error_disk_space,
                                formatBytes(needed), formatBytes(available)),
                            retryable = true, partFile = partFile,
                        )
                    }
                    logger.debug(TAG, "[$packId] Disk space OK: need ${formatBytes(needed)}, available ${formatBytes(available)}")
                }

                // ── Step 3: Breakpoint resume + HTTP streaming ───────────
                logger.debug(TAG, "[$packId] Starting HTTP streaming, partFile=${partFile.absolutePath}")
                val downloadResult = streamDownload(task, partFile, notifId, workerUuid, client)
                if (downloadResult != null) {
                    logger.debug(TAG, "[$packId] Stream returned early: $downloadResult")
                    return@withContext downloadResult
                }

                // ── Step 4: Binary ZIP signature verification ────────────
                val fileSize = partFile.length()
                logger.debug(TAG, "[$packId] Verifying ZIP signature, fileSize=${formatBytes(fileSize)}")
                downloadRepo.markVerifying(packId, platform)
                if (!verifyZipSignature(partFile)) {
                    logger.error(TAG, "[$packId] ZIP signature verification FAILED, deleting $fileSize bytes")
                    partFile.delete()
                    return@withContext fail(
                        packId, platform, workerUuid, startTimeMs,
                        context.getString(R.string.transfer_error_zip_signature),
                        partFile = partFile,
                    )
                }
                logger.debug(TAG, "[$packId] ZIP signature OK")

                // ── Step 5: Atomic deployment to platform directory ──────
                val gamePlatform = GamePlatform.fromApiName(platform) ?: GamePlatform.HMMSIM
                val installer = installerFor(gamePlatform)
                val targetFileName = FilenameCodec.encodeBcsPack(packId, task.targetVersion)

                // Step 5a: Pre-install cleanup — delete ALL existing BCS files
                // for this packId BEFORE install.  Android FUSE normalises
                // zero-width Unicode chars, so two version-different BCS names
                // may collide; removing old files first avoids the collision.
                cleanupOldVersions(packId, gamePlatform)

                // Step 5b: Atomic deployment
                logger.debug(TAG, "[$packId] Installing as ${escapeInvisible(targetFileName)} via ${gamePlatform.apiName} installer")
                val installedFile = installer.install(partFile, targetFileName)
                val exists = installedFile.exists()
                val size = if (exists) installedFile.length() else -1
                logger.debug(TAG, "[$packId] Install complete: target=${installedFile.absolutePath}, " +
                    "exists=$exists, size=${formatBytes(size)}, name=${escapeInvisible(installedFile.name)}")
                if (!exists) {
                    logger.error(TAG, "[$packId] CRITICAL: installed file does not exist after moveAtomically!")
                }

                // ── Step 6: Refresh inventory ──────────────────────────────
                logger.debug(TAG, "[$packId] Refreshing inventory")
                inventoryManager.refresh()

                // ── Step 8: Report success telemetry ─────────────────────
                val durationSec = (System.currentTimeMillis() - startTimeMs) / 1000
                val updatedTask = downloadRepo.getByKey(packId, platform) ?: task
                try {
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
                } catch (e: Exception) {
                    logger.warn(TAG, "[$packId] Telemetry report failed (non-fatal): ${e.message}")
                }

                // ── Step 9: Mark COMPLETED and clean up DB row ───────────
                downloadRepo.deleteByKey(packId, platform)
                notificationManager.notifyResult(packId, platform,
                    notificationManager.buildCompletedNotification(task))
                logger.info(TAG, "Download complete: $packId ($platform) v${task.targetVersion} " +
                    "in ${durationSec}s, ${formatBytes(updatedTask.downloadedBytes)}")
                TransferResult.Success
            } catch (e: Exception) {
                if (!coroutineContext.isActive) {
                    logger.info(TAG, "[$packId] Coroutine cancelled (user pause or system stop), marking PAUSED")
                    withContext(NonCancellable) {
                        downloadRepo.markPaused(packId, platform, workerUuid)
                        notificationManager.cancel(notifId)
                    }
                    return@withContext TransferResult.Paused
                }
                val retryable = e !is HttpStatusException || e.retryable
                logger.error(TAG, "[$packId] Uncaught exception: ${e::class.simpleName}: ${e.message} [retryable=$retryable]")
                fail(
                    packId, platform, workerUuid, startTimeMs,
                    e.toUserFriendlyString(), retryable = retryable,
                    partFile = File(task.tempFilePath),
                )
            }
        }

    // ── DevSpec ban simulation ─────────────────────────────────────

    private suspend fun simulateBan(
        task: DownloadTaskEntity,
        workerUuid: String,
        notifId: Int,
        startTimeMs: Long,
    ): TransferResult {
        val claimed = downloadRepo.claimRunning(task.packId, task.platform, workerUuid)
        if (!claimed) return TransferResult.Paused
        notificationManager.notify(notifId, notificationManager.buildProgressNotification(task))
        delay(Random.nextLong(5000, 10001).milliseconds)
        return fail(
            task.packId, task.platform, workerUuid, startTimeMs,
            "Connection reset by peer",
        )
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
        workerUuid: String,
        client: OkHttpClient,
    ): TransferResult? {
        partFile.parentFile?.mkdirs()

        var existingBytes = if (partFile.exists()) partFile.length() else 0L
        logger.debug(TAG, "[${task.packId}] Existing .part size: ${formatBytes(existingBytes)}, " +
            "partFile exists=${partFile.exists()}")

        val request = buildDownloadRequest(task, existingBytes)
        logger.debug(TAG, "[${task.packId}] HTTP request: ${request.method} ${request.url}, " +
            "Range=${request.header("Range") ?: "none"}, " +
            "If-Range=${request.header("If-Range") ?: "none"}")

        val call = client.newCall(request)
        currentCoroutineContext().job.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }

        val response = try {
            call.execute()
        } catch (e: Exception) {
            logger.error(TAG, "[${task.packId}] HTTP call failed: ${e::class.simpleName}: ${e.message}")
            throw e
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
                    // Validate Content-Range start matches our requested offset
                    val rangeStart = contentRange?.let {
                        Regex("""bytes (\d+)-""").find(it)?.groupValues?.get(1)?.toLongOrNull()
                    }
                    if (rangeStart != null && rangeStart != existingBytes) {
                        logger.warn(TAG, "[${task.packId}] Content-Range start $rangeStart != " +
                            "existingBytes $existingBytes, discarding and retrying from scratch")
                        partFile.delete()
                        return retryFromScratch(task, partFile, notifId, workerUuid, client)
                    }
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
                    return retryFromScratch(task, partFile, notifId, workerUuid, client)
                }
                else -> {
                    val bodySnippet = try {
                        val raw = resp.peekBody(1024).string()
                        extractErrorBody(raw, resp.header("Content-Type"))
                    } catch (_: Exception) { "" }
                    val detail = bodySnippet.ifBlank { resp.message }
                    throw HttpStatusException(resp.code, detail)
                }
            }

            return streamResponseToFile(task, resp, partFile, existingBytes, notifId, workerUuid)
        }
    }

    /**
     * Discards the `.part` file and re-requests the download from byte 0.
     * Used by both the 416 handler and the Content-Range mismatch handler.
     */
    private suspend fun retryFromScratch(
        task: DownloadTaskEntity,
        partFile: File,
        notifId: Int,
        workerUuid: String,
        client: OkHttpClient,
    ): TransferResult? {
        val retryRequest = buildDownloadRequest(task, 0L)
        val retryCall = client.newCall(retryRequest)
        currentCoroutineContext().job.invokeOnCompletion { cause ->
            if (cause != null) retryCall.cancel()
        }
        val retryResponse = retryCall.execute()
        logger.debug(TAG, "[${task.packId}] Retry response: HTTP ${retryResponse.code}")
        return retryResponse.use { retryResp ->
            validateResponseCode(retryResp)
            retryResp.header("ETag")?.let { etag ->
                downloadRepo.updateEtag(task.packId, task.platform, etag)
            }
            streamResponseToFile(task, retryResp, partFile, 0L, notifId, workerUuid)
        }
    }

    /** Validates that a response has an acceptable status code. */
    private fun validateResponseCode(resp: okhttp3.Response) {
        when (resp.code) {
            200, 206 -> { /* OK */ }
            else -> {
                val bodySnippet = try {
                    val raw = resp.peekBody(1024).string()
                    extractErrorBody(raw, resp.header("Content-Type"))
                } catch (_: Exception) { "" }
                val detail = bodySnippet.ifBlank { resp.message }
                throw HttpStatusException(resp.code, detail)
            }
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
        workerUuid: String,
    ): TransferResult? {
        val body = response.body
        val contentLength = body.contentLength()
        // Preserve previously-known totalBytes when server omits Content-Length
        val totalBytes = if (contentLength > 0) {
            existingBytes + contentLength
        } else if (task.totalBytes > 0) {
            task.totalBytes
        } else {
            0L
        }
        val streamStartMs = System.currentTimeMillis()

        logger.debug(TAG, "[${task.packId}] Stream start: contentLength=${formatBytes(contentLength)}, " +
            "existingBytes=${formatBytes(existingBytes)}, totalBytes=${formatBytes(totalBytes)}, " +
            "append=${existingBytes > 0}")

        // Update total in DB immediately so pause always has the latest total
        if (totalBytes > 0) {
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

                    // Rate-limited progress updates (every 500ms)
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
            // Wrapped in NonCancellable so the suspend DAO call actually executes
            withContext(NonCancellable) {
                downloadRepo.markPaused(task.packId, task.platform, workerUuid)
                notificationManager.cancel(notifId)
            }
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
            log.warn("Zip rejected: file missing or too small: {} ({} bytes)", file.absolutePath, file.length())
            return false
        }

        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(4)
            raf.seek(0)
            if (raf.read(header) != 4) {
                log.warn("Zip rejected: cannot read header from {} ({} bytes)", file.absolutePath, file.length())
                return false
            }
            if (header[0] != 0x50.toByte() || header[1] != 0x4B.toByte() ||
                header[2] != 0x03.toByte() || header[3] != 0x04.toByte()
            ) {
                val got = header.joinToString("") { "%02X".format(it.toInt() and 0xFF) }
                logger.debug(TAG, "ZIP verify: PK header mismatch at offset 0: got 0x$got")
                log.warn(
                    "Zip rejected: PK header mismatch in {} ({} bytes): got 0x{}",
                    file.absolutePath, file.length(), got,
                )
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
            log.warn(
                "Zip rejected: EOCD not found in last {} bytes of {} ({} bytes)",
                searchWindowSize, file.absolutePath, file.length(),
            )
            return false
        }
    }

    // ── Old version cleanup ───────────────────────────────────────

    /**
     * Deletes **all** BCS files for [packId] from the platform target directory.
     *
     * Called **before** [PlatformInstaller.install] to avoid filename collisions
     * caused by Android FUSE normalising zero-width Unicode characters (which makes
     * version-different BCS filenames resolve to the same directory entry).
     *
     * Uses a fresh [File.listFiles] scan instead of the in-memory inventory to
     * guarantee we see every file currently on disk.
     */
    private fun cleanupOldVersions(packId: String, platform: GamePlatform) {
        val dir = targetDirFor(platform)
        val files = dir.listFiles()
        if (files == null) {
            logger.debug(TAG, "[$packId] Pre-install cleanup: listFiles()=null for ${dir.absolutePath}")
            return
        }

        var deletedCount = 0
        for (file in files) {
            if (!file.isFile) continue
            if (!file.name.endsWith(".zip", ignoreCase = true)) continue
            val parsed = FilenameCodec.parse(file, platform)
            if (parsed is ParsedLocalFile.ManagedBcs && parsed.packId == packId) {
                val escaped = escapeInvisible(file.name)
                try {
                    val deleted = file.delete()
                    logger.info(TAG, "[$packId] Pre-install cleanup: $escaped v${parsed.version} " +
                        "(deleted=$deleted)")
                    if (deleted) deletedCount++
                } catch (e: Exception) {
                    logger.warn(TAG, "[$packId] Pre-install cleanup failed: $escaped: ${e.message}")
                }
            }
        }

        if (deletedCount == 0) {
            logger.debug(TAG, "[$packId] Pre-install cleanup: no existing BCS files found")
        }
    }

    private fun targetDirFor(platform: GamePlatform): File = when (platform) {
        GamePlatform.HMMSIM -> workspace.getHmmsimDir()
        GamePlatform.HMMSIM_LEGACY -> workspace.getLegacyDownloadDir()
    }

    // ── Helpers ────────────────────────────────────────────────────

    private fun installerFor(platform: GamePlatform): PlatformInstaller = when (platform) {
        GamePlatform.HMMSIM -> hmmsimInstaller
        GamePlatform.HMMSIM_LEGACY -> legacyInstaller
    }

    /**
     * Records a failure: marks the DB, posts a notification, and reports telemetry.
     * Reads the latest task snapshot from DB for accurate progress reporting.
     * Deletes the `.part` file for non-retryable failures if [partFile] is provided.
     */
    private suspend fun fail(
        packId: String,
        platform: String,
        workerUuid: String,
        startTimeMs: Long,
        message: String,
        retryable: Boolean = true,
        partFile: File? = null,
    ): TransferResult.Failed {
        val durationSec = (System.currentTimeMillis() - startTimeMs) / 1000
        val latestTask = downloadRepo.getByKey(packId, platform)
        downloadRepo.markFailed(packId, platform, workerUuid, message, retryable)

        if (!retryable && partFile != null && partFile.exists()) {
            partFile.delete()
            logger.debug(TAG, "[$packId] Deleted .part file (non-retryable failure)")
        }

        val displayTask = (latestTask ?: DownloadTaskEntity(
            packId = packId, platform = platform, authorEmail = "",
            targetVersion = "", titleLo = packId, titleEn = "",
            thumbnailUrl = "", entryDownloadUrl = "", referer = "", tempFilePath = "",
        )).copy(errorMessage = message)

        notificationManager.notifyResult(packId, platform,
            notificationManager.buildFailedNotification(displayTask))

        try {
            telemetryRepo.reportDownload(
                status = "ERROR",
                pkgVsId = "${packId}_${latestTask?.targetVersion ?: ""}",
                url = latestTask?.entryDownloadUrl ?: "",
                duration = durationSec,
                downloaded = latestTask?.downloadedBytes ?: 0L,
                total = latestTask?.totalBytes ?: 0L,
                extra = message,
            )
        } catch (e: Exception) {
            logger.warn(TAG, "[$packId] Error telemetry report failed (non-fatal): ${e.message}")
        }

        logger.error(TAG, "Download failed: $packId ($platform): $message [retryable=$retryable]")
        return TransferResult.Failed(message, retryable)
    }

    /**
     * Extracts a user-readable error snippet from an HTTP response body.
     * If the content type indicates HTML, uses ksoup to strip markup properly;
     * otherwise returns the raw text truncated.
     */
    private fun extractErrorBody(raw: String, contentType: String?): String {
        val isHtml = contentType?.contains("html", ignoreCase = true) == true
                || raw.trimStart().startsWith("<", ignoreCase = true)
        return if (isHtml) {
            extractTextFromHtml(raw, maxLength = 256)
        } else {
            raw.trim().take(256)
        }
    }

    companion object {
        private const val TAG = "TransferExecutor"
        private const val PROGRESS_INTERVAL_MS = 500L
        private const val PROGRESS_EMA_TAU_MS = 3000.0
        private const val EOCD_SEARCH_WINDOW = 65536L + 22L
        private const val SPACE_BUFFER_BYTES = 10L * 1024 * 1024 // 10 MB safety margin

        private fun formatBytes(bytes: Long): String = when {
            bytes < 0 -> "${bytes}B"
            bytes < 1024 -> "${bytes}B"
            bytes < 1024 * 1024 -> "%.1fKB".format(bytes / 1024.0)
            bytes < 1024 * 1024 * 1024 -> "%.2fMB".format(bytes / (1024.0 * 1024))
            else -> "%.2fGB".format(bytes / (1024.0 * 1024 * 1024))
        }

        private fun escapeInvisible(s: String): String = buildString {
            for (c in s) {
                if (c.code in 0x20..0x7E) append(c)
                else append("\\u%04X".format(c.code))
            }
        }
    }
}
