package me.zincbox.tscs.data.transfer

import android.content.Context
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.toUserFriendlyString
import me.zincbox.tscs.core.crypto.ChecksumSigner
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.database.DownloadTaskEntity
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.network.RedirectCookieJar
import me.zincbox.tscs.core.storage.ExternalWorkspace
import me.zincbox.tscs.core.storage.FilenameCodec
import me.zincbox.tscs.core.storage.HmmsimInstaller
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.LegacyInstaller
import me.zincbox.tscs.core.storage.ParsedLocalFile
import me.zincbox.tscs.core.storage.PlatformInstaller
import me.zincbox.tscs.core.storage.deleteDownloadTempFile
import me.zincbox.tscs.core.storage.isPathInsideDownloadsDir
import me.zincbox.tscs.data.repository.CancelOutcome
import me.zincbox.tscs.data.repository.DownloadRepository
import me.zincbox.tscs.data.repository.UgcRepository
import me.zincbox.tscs.data.telemetry.DownloadErrorKind
import me.zincbox.tscs.data.telemetry.DownloadFailure
import me.zincbox.tscs.data.telemetry.RemovalReason
import me.zincbox.tscs.data.telemetry.Telemetry
import me.zincbox.tscs.data.telemetry.TelemetryPayloads
import me.zincbox.tscs.di.DownloadHttpClient
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.net.SocketTimeoutException
import java.util.UUID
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
    val detail: String = "",
) : RuntimeException("HTTP $code: $message") {

    companion object {
        val RETRYABLE_STATUS_CODES: Set<Int> = setOf(
            408, 425, 429, 500, 502, 503, 504, 529
        )
    }
}

internal class DownloadException(
    val failure: DownloadFailure,
    cause: Throwable? = null,
) : RuntimeException(failure.userMessage, cause)

internal fun mapDownloadError(e: Throwable): DownloadFailure = when (e) {
    is DownloadException -> e.failure
    is HttpStatusException -> DownloadFailure(
        kind = DownloadErrorKind.HTTP,
        http = e.code,
        detail = e.detail,
        userMessage = e.message ?: "HTTP ${e.code}",
        retryable = e.retryable,
    )
    is SocketTimeoutException, is InterruptedIOException -> DownloadFailure(
        kind = DownloadErrorKind.TIMEOUT,
        http = null,
        detail = TelemetryPayloads.throwableDetail(e),
        userMessage = e.toUserFriendlyString(),
        retryable = true,
    )
    is IOException -> DownloadFailure(
        kind = DownloadErrorKind.NETWORK,
        http = null,
        detail = TelemetryPayloads.throwableDetail(e),
        userMessage = e.toUserFriendlyString(),
        retryable = true,
    )
    else -> DownloadFailure(
        kind = DownloadErrorKind.UNKNOWN,
        http = null,
        detail = TelemetryPayloads.throwableDetail(e),
        userMessage = e.toUserFriendlyString(),
        retryable = true,
    )
}

internal fun isStrongEtag(etag: String?): Boolean {
    val value = etag?.trim() ?: return false
    return value.isNotEmpty() && !value.startsWith("W/")
}

internal fun canResumeFromPartial(existingBytes: Long, etag: String?): Boolean =
    existingBytes > 0L && isStrongEtag(etag)

internal data class ParsedContentRange(val start: Long, val end: Long, val total: Long?)

private val CONTENT_RANGE_REGEX =
    Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)

internal fun parseContentRange(header: String?): ParsedContentRange? {
    val value = header?.trim() ?: return null
    val match = CONTENT_RANGE_REGEX.matchEntire(value) ?: return null
    val start = match.groupValues[1].toLongOrNull() ?: return null
    val end = match.groupValues[2].toLongOrNull() ?: return null
    val totalText = match.groupValues[3]
    val total = if (totalText == "*") null else totalText.toLongOrNull() ?: return null
    if (start < 0L || end < start) return null
    if (total != null && end >= total) return null
    return ParsedContentRange(start, end, total)
}

/**
 * Total transfer size derived from an accepted response's headers, or 0 when it cannot be
 * determined. This is intentionally independent from any display-size string or stale task row.
 */
internal fun acceptedResponseTotalBytes(
    responseCode: Int,
    existingBytes: Long,
    contentLength: Long,
    contentRange: String?,
): Long {
    if (responseCode == 200) {
        return contentLength.takeIf { it > 0L } ?: 0L
    }
    if (responseCode == 206) {
        parseContentRange(contentRange)?.total?.let { return it }
        if (contentLength > 0L && existingBytes >= 0L && existingBytes <= Long.MAX_VALUE - contentLength) {
            return existingBytes + contentLength
        }
    }
    return 0L
}

/** Remaining response bytes plus the write margin, saturating instead of overflowing. */
internal fun requiredDiskSpaceBytes(totalBytes: Long, existingBytes: Long, bufferBytes: Long): Long {
    if (totalBytes <= 0L) return 0L
    val remaining = (totalBytes - existingBytes.coerceAtLeast(0L)).coerceAtLeast(0L)
    val buffer = bufferBytes.coerceAtLeast(0L)
    return if (remaining > Long.MAX_VALUE - buffer) Long.MAX_VALUE else remaining + buffer
}

/**
 * Removes every managed BCS file of [packId] from [dir] before a new version is installed.
 *
 * BCS filenames encode the version using zero-width Unicode characters. On some Android
 * external-storage FUSE configurations a name lookup for the new version resolves to the
 * old version's directory entry. Installing first and deleting "old" files afterwards made
 * the directory scan return the old spelling of the newly written entry; deleting that
 * spelling removed the installed file too. Both versions vanished deterministically -- the
 * old "atomic" replacement was very effective at losing files, just not at replacing them.
 *
 * Break-before-make is intentional: we accept a short window with no installed version
 * because keeping both names briefly loses data on affected filesystems. Do not move this
 * cleanup after [me.zincbox.tscs.core.storage.PlatformInstaller.install].
 */
internal fun deleteExistingPackVersionsBeforeInstall(
    dir: File,
    platform: GamePlatform,
    packId: String,
    targetPath: File,
): List<ParsedLocalFile.ManagedBcs> {
    val files = dir.listFiles() ?: throw IOException("Cannot list target directory: $dir")
    val deleted = mutableListOf<ParsedLocalFile.ManagedBcs>()
    for (file in files) {
        if (!file.isFile || !file.name.endsWith(".zip", ignoreCase = true)) continue
        val parsed = FilenameCodec.parse(file, platform)
        if (parsed !is ParsedLocalFile.ManagedBcs || parsed.packId != packId) continue

        if (!file.delete() || file.exists()) {
            throw IOException("Failed to remove old package file before install: ${file.absolutePath}")
        }
        deleted += parsed
    }

    // Verify both the actual directory listing and the intended target spelling. Merely
    // trusting delete()/renameTo() return values is exactly how the previous regression hid.
    val remaining = dir.listFiles() ?: throw IOException("Cannot re-list target directory: $dir")
    val leftover = remaining.firstOrNull { file ->
        if (!file.isFile || !file.name.endsWith(".zip", ignoreCase = true)) return@firstOrNull false
        val parsed = FilenameCodec.parse(file, platform)
        parsed is ParsedLocalFile.ManagedBcs && parsed.packId == packId
    }
    if (leftover != null || targetPath.exists()) {
        throw IOException("Package target is still occupied before install: ${targetPath.absolutePath}")
    }
    return deleted
}

/**
 * Core streaming download engine.
 *
 * - Per-key [Mutex] ensures at most one execution per `(packId, platform)` at a time.
 *   Global concurrency is controlled at the scheduler level ([DownloadScheduler]).
 * - Supports breakpoint resume (`Range` header with `206` / `200` / `416` handling).
 * - Applies DevSpec ban simulation for negative throttle values.
 * - Performs binary ZIP signature verification (PK magic + EOCD marker).
 * - Clears old standard-pack versions of the same `(packId, platform)` before deploying the
 *   verified pack via [PlatformInstaller]; see [deleteExistingPackVersionsBeforeInstall].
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
    private val telemetry: Telemetry,
    private val ugcRepo: UgcRepository,
    private val notificationManager: DownloadNotificationManager,
) {
    private val log = AppLog.logger<PackTransferExecutor>()
    private val executionLocks = ConcurrentHashMap<String, Mutex>()

    private class ByteCounter {
        var bytes: Long = 0L
            private set

        fun add(read: Int) {
            if (read > 0) bytes += read
        }
    }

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
        return mutex.withLock {
            doExecute(packId, platform, workerUuid)
        }
    }

    private suspend fun doExecute(
        packId: String,
        platform: String,
        workerUuid: String,
    ): TransferResult = withContext(Dispatchers.IO) io@ {
        val attemptStartMs = SystemClock.elapsedRealtime()
        val attemptTask = try {
            val task = downloadRepo.getByKey(packId, platform)
            if (task == null) {
                log.warn("[{}] Task not found in database, aborting", packId)
                return@io TransferResult.Failed("Task not found in database")
            }

            log.debug(
                "[{}] Task loaded: status={}, version={}, installMode={}, downloaded={}/{}, url={}, etag={}",
                packId, task.status, task.targetVersion, task.installMode,
                task.downloadedBytes, task.totalBytes, task.entryDownloadUrl, task.etag ?: "null",
            )

            val claimed = downloadRepo.beginAttempt(
                packId, platform, workerUuid, UUID.randomUUID().toString(),
            )
            if (claimed == null) {
                log.debug("[{}] Attempt claim failed (task was paused/cancelled/not ready), exiting quietly", packId)
                return@io TransferResult.Paused
            }
            currentCoroutineContext().ensureActive()
            claimed
        } catch (e: CancellationException) {
            log.info("[{}] Cancelled during attempt claim", packId)
            withContext(NonCancellable) {
                try {
                    val durMs = (SystemClock.elapsedRealtime() - attemptStartMs).coerceAtLeast(0L)
                    downloadRepo.finishClaimCancelled(packId, platform, workerUuid, durMs)
                } catch (cleanup: Exception) {
                    log.warn("[{}] Claim cancellation cleanup failed", packId, cleanup)
                }
            }
            throw e
        } catch (e: Exception) {
            log.error("[{}] Attempt claim failed", packId, e)
            withContext(NonCancellable) {
                try {
                    val durMs = (SystemClock.elapsedRealtime() - attemptStartMs).coerceAtLeast(0L)
                    downloadRepo.finishClaimCancelled(packId, platform, workerUuid, durMs)
                } catch (cleanup: Exception) {
                    log.warn("[{}] Claim failure cleanup failed", packId, cleanup)
                }
            }
            return@io TransferResult.Failed(e.toUserFriendlyString(), retryable = true)
        }

        val client = httpClient.newBuilder().cookieJar(RedirectCookieJar()).build()
        val notifId = notificationManager.notificationIdFor(packId, platform)
        val counter = ByteCounter()
        val partFile = File(attemptTask.tempFilePath)
        val downloadsDir = workspace.getDownloadsDir()

        try {
            if (!isPathInsideDownloadsDir(attemptTask.tempFilePath, downloadsDir)) {
                log.error(
                    "[{}] Refusing unsafe temp path outside downloads dir: {}",
                    packId, attemptTask.tempFilePath,
                )
                return@io failAttempt(
                    attemptTask,
                    attemptStartMs,
                    counter,
                    DownloadFailure(
                        kind = DownloadErrorKind.UNKNOWN,
                        http = null,
                        detail = "Temp path outside downloads dir: ${attemptTask.tempFilePath}",
                        userMessage = "Invalid download task",
                        retryable = false,
                    ),
                    partFile,
                    deletePart = false,
                )
            }
            if (!FilenameCodec.isValidPackId(packId) ||
                !FilenameCodec.isValidVersionForFile(attemptTask.targetVersion)
            ) {
                log.error(
                    "[{}] Refusing invalid pack metadata: packId='{}', version='{}'",
                    packId, packId, attemptTask.targetVersion,
                )
                return@io failAttempt(
                    attemptTask,
                    attemptStartMs,
                    counter,
                    DownloadFailure(
                        kind = DownloadErrorKind.UNKNOWN,
                        http = null,
                        detail = "Invalid packId/version metadata",
                        userMessage = "Invalid package metadata",
                        retryable = false,
                    ),
                    partFile,
                    deletePart = false,
                )
            }

            if (attemptTask.throttleValue < 0) {
                log.debug("[{}] Throttle={}", packId, attemptTask.throttleValue)
                notificationManager.notify(notifId, notificationManager.buildProgressNotification(attemptTask))
                delay(Random.nextLong(5000, 10001).milliseconds)
                return@io failAttempt(
                    attemptTask,
                    attemptStartMs,
                    counter,
                    DownloadFailure(
                        kind = DownloadErrorKind.NETWORK,
                        http = null,
                        detail = "Connection reset by peer",
                        userMessage = "Connection reset by peer",
                        retryable = true,
                    ),
                    partFile,
                )
            }

            notificationManager.cancelResult(packId, platform)
            notificationManager.notify(notifId, notificationManager.buildProgressNotification(attemptTask))

            streamDownload(attemptTask, partFile, notifId, client, counter)
            currentCoroutineContext().ensureActive()

            // Streaming finished: verification/deployment is a non-cancellable commit
            // section. Pause/cancel requests arriving here are intentionally deferred;
            // completion wins.
            return@io withContext(NonCancellable) {
                try {
                    if (!downloadRepo.markVerifying(attemptTask)) {
                        log.warn("[{}] Attempt superseded before verification", packId)
                        return@withContext TransferResult.Failed("Attempt superseded")
                    }

                    val fileSize = partFile.length()
                    if (!verifyZipSignature(partFile)) {
                        log.error("[{}] ZIP signature verification failed after reading {} bytes", packId, fileSize)
                        deleteDownloadTempFile(partFile.absolutePath, downloadsDir)
                        return@withContext failAttempt(
                            attemptTask,
                            attemptStartMs,
                            counter,
                            DownloadFailure(
                                kind = DownloadErrorKind.CORRUPT,
                                http = null,
                                detail = "ZIP signature verification failed size=$fileSize file=${partFile.absolutePath}",
                                userMessage = context.getString(R.string.transfer_error_zip_signature),
                                retryable = true,
                            ),
                            partFile,
                        )
                    }

                    val gamePlatform = GamePlatform.fromApiName(platform) ?: GamePlatform.HMMSIM
                    val installer = installerFor(gamePlatform)
                    val targetFileName = FilenameCodec.encodeBcsPack(
                        packId = packId,
                        version = attemptTask.targetVersion,
                        hidden = installer.hidesFiles,
                    )
                    val targetPath = File(targetDirFor(gamePlatform), targetFileName)

                    val deletedOldVersions = try {
                        deleteExistingPackVersionsBeforeInstall(
                            dir = targetDirFor(gamePlatform),
                            platform = gamePlatform,
                            packId = packId,
                            targetPath = targetPath,
                        )
                    } catch (e: Exception) {
                        refreshInventoryAfterFailedDeploy(packId)
                        throw deployException(
                            "pre-install cleanup failed target=$targetFileName: ${e.message}",
                            e,
                        )
                    }
                    deletedOldVersions.forEach { old ->
                        log.debug(
                            "[{}] Pre-install cleanup removed {} v{}",
                            packId, escapeInvisible(old.file.name), old.version,
                        )
                    }
                    if (deletedOldVersions.isNotEmpty()) {
                        try {
                            telemetry.recordFilesRemoved(deletedOldVersions, RemovalReason.UPGRADE_REPLACE)
                        } catch (e: Exception) {
                            log.warn("[{}] Failed to record pre-install removals (non-fatal)", packId, e)
                        }
                    }

                    val installedFile = try {
                        installer.install(partFile, targetFileName)
                    } catch (e: Exception) {
                        refreshInventoryAfterFailedDeploy(packId)
                        throw deployException("install failed target=$targetFileName: ${e.message}", e)
                    }
                    if (!installedFile.exists()) {
                        refreshInventoryAfterFailedDeploy(packId)
                        throw deployException("installed target missing: ${installedFile.absolutePath}")
                    }
                    log.debug(
                        "[{}] Installed target={} exists=true size={}",
                        packId, installedFile.absolutePath, formatBytes(installedFile.length()),
                    )

                    try {
                        inventoryManager.refresh()
                    } catch (e: Exception) {
                        log.warn("[{}] Inventory refresh after install failed (non-fatal)", packId, e)
                    }

                    try {
                        ugcRepo.reportDownload(packId, attemptTask.targetVersion, attemptTask.authorEmail)
                    } catch (e: Exception) {
                        log.warn("[{}] UGC download report failed (non-fatal)", packId, e)
                    }

                    val durMs = (SystemClock.elapsedRealtime() - attemptStartMs).coerceAtLeast(0L)
                    val finished = downloadRepo.finishComplete(attemptTask, counter.bytes, durMs)
                    if (!finished) {
                        log.warn("[{}] Attempt superseded before completion", packId)
                        return@withContext TransferResult.Failed("Attempt superseded")
                    }
                    notificationManager.notifyResult(
                        packId,
                        platform,
                        notificationManager.buildCompletedNotification(attemptTask),
                    )
                    log.info(
                        "Download complete: {} ({}) v{} in {}ms, {}",
                        packId, platform, attemptTask.targetVersion, durMs, formatBytes(counter.bytes),
                    )
                    TransferResult.Success
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val failure = mapDownloadError(e)
                    log.error("[{}] Post-download step failed (retryable={})", packId, failure.retryable, e)
                    failAttempt(attemptTask, attemptStartMs, counter, failure, partFile)
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException || !currentCoroutineContext().isActive) {
                log.info("[{}] Coroutine cancelled (user pause/system stop/abort)", packId)
                withContext(NonCancellable) {
                    val durMs = (SystemClock.elapsedRealtime() - attemptStartMs).coerceAtLeast(0L)
                    when (downloadRepo.finishCancelled(attemptTask, counter.bytes, durMs)) {
                        CancelOutcome.ABORTED -> {
                            deleteDownloadTempFile(partFile.absolutePath, downloadsDir)
                            notificationManager.cancel(notifId)
                            TransferResult.Paused
                        }
                        CancelOutcome.PAUSED -> {
                            notificationManager.cancel(notifId)
                            TransferResult.Paused
                        }
                        CancelOutcome.STALE -> TransferResult.Failed("Attempt superseded")
                    }
                }
            } else {
                val failure = mapDownloadError(e)
                log.error("[{}] Uncaught exception (retryable={})", packId, failure.retryable, e)
                failAttempt(attemptTask, attemptStartMs, counter, failure, partFile)
            }
        }
    }

    private fun diskWriteException(e: IOException): DownloadException = DownloadException(
        DownloadFailure(
            kind = DownloadErrorKind.DISK,
            http = null,
            detail = TelemetryPayloads.throwableDetail(e),
            userMessage = e.toUserFriendlyString(),
            retryable = true,
        ),
        e,
    )

    /**
     * Checks once, after response validation and before the output stream is opened, using
     * the total derived from this response. Unknown-length responses proceed and rely on
     * write-error mapping; a stale task.totalBytes value is never used for this decision.
     */
    private fun ensureSufficientSpaceBeforeWrite(
        task: DownloadTaskEntity,
        partFile: File,
        existingBytes: Long,
        responseTotalBytes: Long,
    ) {
        if (responseTotalBytes <= 0L) return
        val parent = partFile.parentFile ?: return
        parent.mkdirs()
        val needed = requiredDiskSpaceBytes(responseTotalBytes, existingBytes, SPACE_BUFFER_BYTES)
        val available = try {
            android.os.StatFs(parent.absolutePath).availableBytes
        } catch (e: Exception) {
            log.warn("[{}] Unable to query disk space; continuing to write-error handling", task.packId, e)
            return
        }
        if (available < needed) {
            log.warn(
                "[{}] Insufficient disk space before write: need {}, available {}",
                task.packId, formatBytes(needed), formatBytes(available),
            )
            val message = context.getString(
                R.string.transfer_error_disk_space,
                formatBytes(needed),
                formatBytes(available),
            )
            throw DownloadException(
                DownloadFailure(
                    kind = DownloadErrorKind.DISK,
                    http = null,
                    detail = message,
                    userMessage = message,
                    retryable = true,
                )
            )
        }
    }

    private fun deployException(message: String, cause: Throwable? = null): DownloadException {
        val wrapped = if (cause != null) {
            IllegalStateException(message, cause)
        } else {
            IllegalStateException(message)
        }
        return DownloadException(
            DownloadFailure(
                kind = DownloadErrorKind.DEPLOY,
                http = null,
                detail = TelemetryPayloads.throwableDetail(wrapped),
                userMessage = wrapped.toUserFriendlyString(),
                retryable = true,
            ),
            wrapped,
        )
    }

    // ── HTTP streaming with breakpoint resume ─────────────────────

    @OptIn(InternalCoroutinesApi::class)
    private suspend fun streamDownload(
        task: DownloadTaskEntity,
        partFile: File,
        notifId: Int,
        client: OkHttpClient,
        counter: ByteCounter,
    ) {
        partFile.parentFile?.mkdirs()

        var existingBytes = if (partFile.exists()) partFile.length() else 0L
        val resumeEtag = task.etag?.trim()?.takeIf { isStrongEtag(it) }
        if (existingBytes > 0L && !canResumeFromPartial(existingBytes, resumeEtag)) {
            log.warn(
                "[{}] Discarding {} without strong ETag; restarting from 0",
                task.packId, formatBytes(existingBytes),
            )
            partFile.delete()
            existingBytes = 0L
        }

        val request = buildDownloadRequest(task, existingBytes)
        log.debug(
            "[{}] HTTP {} {} range={} ifRange={} existingPart={}",
            task.packId, request.method, request.url,
            request.header("Range") ?: "none",
            request.header("If-Range") ?: "none",
            formatBytes(existingBytes),
        )

        val call = client.newCall(request)
        currentCoroutineContext().job.invokeOnCompletion(onCancelling = true) { cause ->
            if (cause != null) call.cancel()
        }

        val response = try {
            call.execute()
        } catch (e: Exception) {
            log.error("[{}] HTTP call failed", task.packId, e)
            throw e
        }

        response.use { resp ->
            val respEtag = resp.header("ETag")
            val contentRange = resp.header("Content-Range")
            val contentLength = resp.header("Content-Length")
            val acceptRanges = resp.header("Accept-Ranges")
            log.debug(
                "[{}] HTTP {} {} contentLength={} contentRange={} acceptRanges={} etag={} redirectedUrl={}",
                task.packId, resp.code, resp.message, contentLength, contentRange,
                acceptRanges, respEtag, resp.request.url,
            )

            when (resp.code) {
                206 -> {
                    val parsedRange = parseContentRange(contentRange)
                    val invalid206 = existingBytes <= 0L ||
                        resumeEtag == null ||
                        parsedRange == null ||
                        parsedRange.start != existingBytes ||
                        respEtag == null ||
                        !isStrongEtag(respEtag) ||
                        respEtag.trim() != resumeEtag
                    if (invalid206) {
                        log.warn(
                            "[{}] Invalid 206 response (existing={}, contentRange={}, etag={}, resumeEtag={}), discarding and retrying from scratch",
                            task.packId, existingBytes, contentRange, respEtag, resumeEtag,
                        )
                        partFile.delete()
                        retryFromScratch(task, partFile, notifId, client, counter)
                        return
                    }
                    saveResponseEtag(task, respEtag)
                    log.debug("[{}] 206 Partial Content: resuming from {}", task.packId, formatBytes(existingBytes))
                }
                200 -> {
                    saveResponseEtag(task, respEtag)
                    if (existingBytes > 0L) {
                        log.debug(
                            "[{}] 200 OK: server ignored Range, discarding {} existing data",
                            task.packId, formatBytes(existingBytes),
                        )
                    } else {
                        log.debug("[{}] 200 OK: fresh download", task.packId)
                    }
                    existingBytes = 0L
                    if (partFile.exists()) partFile.delete()
                }
                416 -> {
                    log.warn(
                        "[{}] 416 Range Not Satisfiable: deleting .part ({}), retrying from scratch",
                        task.packId, formatBytes(partFile.length()),
                    )
                    partFile.delete()
                    retryFromScratch(task, partFile, notifId, client, counter)
                    return
                }
                else -> throw buildHttpStatusException(resp)
            }

            streamResponseToFile(task, resp, partFile, existingBytes, notifId, counter)
        }
    }

    /**
     * Discards the `.part` file and re-requests the download from byte 0.
     * Used by both the 416 handler and the invalid/Content-Range 206 handler.
     */
    @OptIn(InternalCoroutinesApi::class)
    private suspend fun retryFromScratch(
        task: DownloadTaskEntity,
        partFile: File,
        notifId: Int,
        client: OkHttpClient,
        counter: ByteCounter,
    ) {
        val retryRequest = buildDownloadRequest(task, 0L)
        val retryCall = client.newCall(retryRequest)
        currentCoroutineContext().job.invokeOnCompletion(onCancelling = true) { cause ->
            if (cause != null) retryCall.cancel()
        }
        val retryResponse = retryCall.execute()
        log.debug("[{}] Retry response: HTTP {}", task.packId, retryResponse.code)
        retryResponse.use { retryResp ->
            validateResponseCode(retryResp)
            saveResponseEtag(task, retryResp.header("ETag"))
            streamResponseToFile(task, retryResp, partFile, 0L, notifId, counter)
        }
    }

    private suspend fun saveResponseEtag(task: DownloadTaskEntity, respEtag: String?) {
        if (isStrongEtag(respEtag)) {
            val etag = respEtag!!.trim()
            downloadRepo.updateEtag(task, etag)
            log.debug("[{}] Saved ETag: {}", task.packId, etag)
        } else {
            downloadRepo.clearEtag(task)
            log.debug("[{}] Cleared ETag (response had no strong ETag)", task.packId)
        }
    }

    private fun validateResponseCode(resp: Response) {
        when (resp.code) {
            200 -> Unit
            else -> throw buildHttpStatusException(resp)
        }
    }

    private fun buildHttpStatusException(resp: Response): HttpStatusException {
        val rawBody = try {
            resp.peekBody(64L * 1024).string()
        } catch (_: Exception) {
            ""
        }
        val contentType = resp.header("Content-Type")
        val plainText = TelemetryPayloads.extractPlainText(rawBody, contentType)
        val userMessage = plainText.take(256).ifBlank { resp.message }
        val detail = TelemetryPayloads.httpErrorDetail(
            code = resp.code,
            reasonPhrase = resp.message,
            requestMethod = resp.request.method,
            requestUrl = resp.request.url.toString(),
            contentType = contentType,
            contentLength = resp.header("Content-Length"),
            server = resp.header("Server"),
            rawBody = rawBody,
        )
        return HttpStatusException(
            code = resp.code,
            message = userMessage,
            retryable = resp.code in HttpStatusException.RETRYABLE_STATUS_CODES,
            detail = detail,
        )
    }

    /**
     * Writes the response body to `partFile` with progress tracking.
     * Cancellation and failures propagate to the caller.
     */
    private suspend fun streamResponseToFile(
        task: DownloadTaskEntity,
        response: Response,
        partFile: File,
        existingBytes: Long,
        notifId: Int,
        counter: ByteCounter,
    ) {
        val body = response.body
        val contentLength = body.contentLength()
        val responseTotalBytes = acceptedResponseTotalBytes(
            responseCode = response.code,
            existingBytes = existingBytes,
            contentLength = contentLength,
            contentRange = response.header("Content-Range"),
        )
        val totalBytes = responseTotalBytes.takeIf { it > 0L } ?: task.totalBytes
        val streamStartMs = System.currentTimeMillis()

        if (totalBytes > 0) {
            downloadRepo.updateProgress(
                task,
                DownloadStatus.RUNNING,
                existingBytes,
                totalBytes,
                0L,
                counter.bytes,
            )
        }
        ensureSufficientSpaceBeforeWrite(task, partFile, existingBytes, responseTotalBytes)

        val buffer = ByteArray(8192)
        var downloaded = existingBytes
        var lastProgressUpdateMs = 0L
        var windowStartMs = System.currentTimeMillis()
        var windowStartBytes = downloaded
        var emaSpeed = 0.0
        var emaInitialized = false

        body.byteStream().use { input ->
            val fos = try {
                FileOutputStream(partFile, existingBytes > 0)
            } catch (e: IOException) {
                throw diskWriteException(e)
            }
            try {
                while (currentCoroutineContext().isActive) {
                    val bytesRead = input.read(buffer)
                    if (bytesRead == -1) break
                    counter.add(bytesRead)
                    try {
                        fos.write(buffer, 0, bytesRead)
                    } catch (e: IOException) {
                        throw diskWriteException(e)
                    }
                    downloaded += bytesRead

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
                            task,
                            DownloadStatus.RUNNING,
                            downloaded,
                            totalBytes,
                            speed,
                            counter.bytes,
                        )
                        val progressTask = task.copy(
                            downloadedBytes = downloaded,
                            totalBytes = totalBytes,
                            speedBytesPerSec = speed,
                        )
                        notificationManager.notify(
                            notifId,
                            notificationManager.buildProgressNotification(progressTask),
                        )

                        lastProgressUpdateMs = now
                        windowStartMs = now
                        windowStartBytes = downloaded
                    }
                }

                try {
                    fos.fd.sync()
                } catch (e: IOException) {
                    throw diskWriteException(e)
                }
            } finally {
                try {
                    fos.close()
                } catch (_: IOException) {
                    // The file was already flushed; close failures are non-fatal here.
                }
            }
        }

        currentCoroutineContext().ensureActive()

        val streamDurationSec = (System.currentTimeMillis() - streamStartMs) / 1000
        log.debug(
            "[{}] Stream complete in {}s, totalWritten={}, fileSize={}",
            task.packId, streamDurationSec, formatBytes(downloaded), formatBytes(partFile.length()),
        )

        downloadRepo.updateProgress(
            task,
            DownloadStatus.RUNNING,
            downloaded,
            totalBytes,
            0L,
            counter.bytes,
        )
    }

    private fun buildDownloadRequest(task: DownloadTaskEntity, existingBytes: Long): Request {
        val uuid = identityManager.currentUuid.value
        val builder = Request.Builder().url(task.entryDownloadUrl)

        builder.header("X-BCS-CHECKSUM", ChecksumSigner.signDownload(
            task.packId, task.authorEmail, uuid,
        ))

        if (!task.cookie.isNullOrBlank()) {
            builder.header("Cookie", task.cookie)
        }
        if (task.referer.isNotBlank()) {
            builder.header("Referer", task.referer)
        }
        if (!task.userAgentOverride.isNullOrBlank()) {
            builder.header("User-Agent", task.userAgentOverride)
        }
        if (task.throttleValue > 0) {
            builder.header("X-BCS-Throttle", task.throttleValue.toString())
        }
        if (canResumeFromPartial(existingBytes, task.etag)) {
            builder.header("Range", "bytes=$existingBytes-")
            builder.header("If-Range", task.etag!!.trim())
        }

        return builder.build()
    }

    // ── Binary ZIP signature verification ─────────────────────────

    internal fun verifyZipSignature(file: File): Boolean {
        if (!file.exists() || file.length() < 22) {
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
                    return true
                }
            }

            log.warn(
                "Zip rejected: EOCD not found in last {} bytes of {} ({} bytes)",
                searchWindowSize, file.absolutePath, file.length(),
            )
            return false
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
     * Old versions may already be gone when deployment fails. Refresh even on the failure
     * path so in-memory inventory does not keep advertising a removed version.
     */
    private suspend fun refreshInventoryAfterFailedDeploy(packId: String) {
        try {
            inventoryManager.refresh()
        } catch (e: Exception) {
            log.warn("[{}] Inventory refresh after failed deploy also failed", packId, e)
        }
    }

    private suspend fun failAttempt(
        attempt: DownloadTaskEntity,
        startMs: Long,
        counter: ByteCounter,
        failure: DownloadFailure,
        partFile: File,
        deletePart: Boolean = false,
    ): TransferResult.Failed {
        val durMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
        if ((!failure.retryable || deletePart) && partFile.exists()) {
            if (deleteDownloadTempFile(partFile.absolutePath, workspace.getDownloadsDir())) {
                log.debug(
                    "[{}] Deleted .part file (retryable={}, deletePart={})",
                    attempt.packId, failure.retryable, deletePart,
                )
            }
        }
        val finished = withContext(NonCancellable) {
            downloadRepo.finishError(attempt, counter.bytes, durMs, failure)
        }
        if (finished) {
            notificationManager.notifyResult(
                attempt.packId,
                attempt.platform,
                notificationManager.buildFailedNotification(
                    attempt.copy(errorMessage = failure.userMessage),
                ),
            )
            log.error(
                "Download failed: {} ({}): {} [retryable={}]",
                attempt.packId, attempt.platform, failure.userMessage, failure.retryable,
            )
        } else {
            log.warn("[{}] Failure dropped: attempt superseded", attempt.packId)
        }
        return TransferResult.Failed(failure.userMessage, failure.retryable)
    }

    companion object {
        private const val PROGRESS_INTERVAL_MS = 500L
        private const val PROGRESS_EMA_TAU_MS = 3000.0
        private const val EOCD_SEARCH_WINDOW = 65536L + 22L
        private const val SPACE_BUFFER_BYTES = 10L * 1024 * 1024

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
