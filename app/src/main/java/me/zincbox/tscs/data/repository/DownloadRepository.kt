package me.zincbox.tscs.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.database.DownloadTaskDao
import me.zincbox.tscs.core.database.DownloadTaskEntity
import me.zincbox.tscs.core.database.TscsDatabase
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.storage.ExternalWorkspace
import me.zincbox.tscs.core.storage.deleteDownloadTempFile
import me.zincbox.tscs.data.telemetry.DownloadFailure
import me.zincbox.tscs.data.telemetry.DownloadResultInfo
import me.zincbox.tscs.data.telemetry.DownloadResultKind
import me.zincbox.tscs.data.telemetry.Telemetry
import me.zincbox.tscs.data.transfer.DownloadScheduler
import me.zincbox.tscs.domain.model.LocalInventory
import me.zincbox.tscs.domain.model.PackPlatformKey
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

enum class CancelOutcome { ABORTED, PAUSED, STALE }

/** Thin wrapper around [DownloadTaskDao] for the data layer boundary. */
@Singleton
class DownloadRepository @Inject constructor(
    private val dao: DownloadTaskDao,
    private val scheduler: DownloadScheduler,
    private val database: TscsDatabase,
    private val telemetry: Telemetry,
    private val workspace: ExternalWorkspace,
) {
    private val log = AppLog.logger<DownloadRepository>()
    private val reconcileDone = AtomicBoolean(false)

    fun observeAll(): Flow<List<DownloadTaskEntity>> = dao.observeAll()

    suspend fun getAll(): List<DownloadTaskEntity> = dao.getAll()

    suspend fun getByKey(packId: String, platform: String): DownloadTaskEntity? =
        dao.getByKey(packId, platform)

    suspend fun upsert(task: DownloadTaskEntity) = dao.upsert(task)

    suspend fun update(task: DownloadTaskEntity) = dao.update(task)

    suspend fun delete(task: DownloadTaskEntity) = dao.delete(task)

    suspend fun deleteByKey(packId: String, platform: String) = dao.deleteByKey(packId, platform)

    suspend fun updateProgress(
        attempt: DownloadTaskEntity,
        status: DownloadStatus,
        downloadedBytes: Long,
        totalBytes: Long,
        speed: Long,
        netBytes: Long,
    ) {
        val workerUuid = attempt.workerUuid ?: return
        dao.updateProgress(
            attempt.packId,
            attempt.platform,
            workerUuid,
            attempt.attNo,
            status,
            downloadedBytes,
            totalBytes,
            speed,
            netBytes.coerceAtLeast(0L),
            System.currentTimeMillis(),
        )
    }

    suspend fun updateEtag(attempt: DownloadTaskEntity, etag: String) {
        val workerUuid = attempt.workerUuid ?: return
        dao.updateEtag(
            attempt.packId,
            attempt.platform,
            workerUuid,
            attempt.attNo,
            etag,
        )
    }

    suspend fun clearEtag(attempt: DownloadTaskEntity) {
        val workerUuid = attempt.workerUuid ?: return
        dao.clearEtag(
            attempt.packId,
            attempt.platform,
            workerUuid,
            attempt.attNo,
        )
    }

    // ── Attempt lifecycle ───────────────────────────────────────────

    suspend fun beginAttempt(
        packId: String,
        platform: String,
        workerUuid: String,
        newDlId: String,
    ): DownloadTaskEntity? = database.withTransaction {
        val row = dao.getByKey(packId, platform) ?: return@withTransaction null
        if (row.status != DownloadStatus.PENDING && row.status != DownloadStatus.QUEUED) {
            return@withTransaction null
        }
        val dlId = row.dlId.ifBlank { newDlId }
        val now = System.currentTimeMillis()
        val updated = dao.claimAttempt(packId, platform, workerUuid, dlId, now)
        if (updated == 0) return@withTransaction null
        row.copy(
            status = DownloadStatus.RUNNING,
            workerUuid = workerUuid,
            dlId = dlId,
            attNo = row.attNo + 1,
            attNetBytes = 0L,
            cancelRequested = false,
            errorMessage = null,
            retryable = true,
            speedBytesPerSec = 0L,
            updatedAtMillis = now,
        )
    }

    suspend fun markVerifying(attempt: DownloadTaskEntity): Boolean {
        val workerUuid = attempt.workerUuid ?: return false
        return dao.markVerifyingAttempt(
            attempt.packId,
            attempt.platform,
            workerUuid,
            attempt.attNo,
            System.currentTimeMillis(),
        ) > 0
    }

    suspend fun finishComplete(
        attempt: DownloadTaskEntity,
        netBytes: Long,
        durMs: Long,
    ): Boolean {
        val committed = database.withTransaction {
            val row = dao.getByKey(attempt.packId, attempt.platform)
                ?: return@withTransaction false
            if (attempt.workerUuid == null ||
                row.workerUuid != attempt.workerUuid ||
                row.attNo != attempt.attNo
            ) {
                return@withTransaction false
            }
            dao.deleteByKey(attempt.packId, attempt.platform)
            true
        }
        if (committed) {
            recordAttemptEvent(attempt, DownloadResultKind.COMPLETE, netBytes, durMs, failure = null)
        }
        return committed
    }

    suspend fun finishError(
        attempt: DownloadTaskEntity,
        netBytes: Long,
        durMs: Long,
        failure: DownloadFailure,
    ): Boolean {
        val workerUuid = attempt.workerUuid ?: return false
        val committed = database.withTransaction {
            val row = dao.getByKey(attempt.packId, attempt.platform)
                ?: return@withTransaction false
            if (row.workerUuid != workerUuid || row.attNo != attempt.attNo) {
                return@withTransaction false
            }
            dao.markFailedAttempt(
                attempt.packId,
                attempt.platform,
                workerUuid,
                attempt.attNo,
                failure.userMessage,
                failure.retryable,
                System.currentTimeMillis(),
            ) > 0
        }
        if (committed) {
            recordAttemptEvent(attempt, DownloadResultKind.ERROR, netBytes, durMs, failure)
        }
        return committed
    }

    suspend fun finishCancelled(
        attempt: DownloadTaskEntity,
        netBytes: Long,
        durMs: Long,
    ): CancelOutcome {
        val workerUuid = attempt.workerUuid ?: return CancelOutcome.STALE
        val outcome = database.withTransaction {
            val row = dao.getByKey(attempt.packId, attempt.platform)
                ?: return@withTransaction CancelOutcome.STALE
            if (row.workerUuid != workerUuid || row.attNo != attempt.attNo) {
                return@withTransaction CancelOutcome.STALE
            }
            when {
                row.cancelRequested -> {
                    if (row.status == DownloadStatus.RUNNING ||
                        row.status == DownloadStatus.VERIFYING ||
                        row.status == DownloadStatus.PAUSED
                    ) {
                        dao.deleteByKey(attempt.packId, attempt.platform)
                        CancelOutcome.ABORTED
                    } else {
                        CancelOutcome.STALE
                    }
                }
                row.status == DownloadStatus.RUNNING || row.status == DownloadStatus.VERIFYING -> {
                    val updated = dao.markPausedAttempt(
                        attempt.packId,
                        attempt.platform,
                        workerUuid,
                        attempt.attNo,
                        System.currentTimeMillis(),
                    )
                    if (updated > 0) CancelOutcome.PAUSED else CancelOutcome.STALE
                }
                row.status == DownloadStatus.PAUSED ||
                    row.status == DownloadStatus.PENDING ||
                    row.status == DownloadStatus.QUEUED -> CancelOutcome.PAUSED
                else -> CancelOutcome.STALE
            }
        }
        when (outcome) {
            CancelOutcome.ABORTED ->
                recordAttemptEvent(attempt, DownloadResultKind.ABORT, netBytes, durMs, failure = null)
            CancelOutcome.PAUSED ->
                recordAttemptEvent(attempt, DownloadResultKind.PAUSED, netBytes, durMs, failure = null)
            CancelOutcome.STALE -> Unit
        }
        return outcome
    }

    /**
     * Cancellation/failure while claiming or immediately after claim.
     * If the claim committed on this worker, finish that attempt normally;
     * otherwise release a still-queued row so the concurrency slot is not leaked.
     */
    suspend fun finishClaimCancelled(
        packId: String,
        platform: String,
        workerUuid: String,
        durMs: Long,
    ) {
        val attemptRow = database.withTransaction {
            val row = dao.getByKey(packId, platform) ?: return@withTransaction null
            if (row.workerUuid == workerUuid &&
                row.attNo >= 1 &&
                row.dlId.isNotEmpty() &&
                (row.status == DownloadStatus.RUNNING ||
                    row.status == DownloadStatus.VERIFYING ||
                    row.status == DownloadStatus.PAUSED)
            ) {
                row
            } else {
                null
            }
        }
        if (attemptRow != null) {
            val outcome = finishCancelled(attemptRow, attemptRow.attNetBytes, durMs)
            if (outcome == CancelOutcome.ABORTED) {
                deleteDownloadTempFile(attemptRow.tempFilePath, workspace.getDownloadsDir())
            }
            return
        }
        database.withTransaction {
            dao.markUnclaimedPaused(packId, platform, System.currentTimeMillis())
        }
    }

    private fun recordAttemptEvent(
        attempt: DownloadTaskEntity,
        result: DownloadResultKind,
        netBytes: Long,
        durMs: Long?,
        failure: DownloadFailure?,
    ) {
        telemetry.recordDownloadResult(
            DownloadResultInfo(
                pkg = attempt.packId,
                ver = attempt.targetVersion,
                platform = attempt.platform,
                dlId = attempt.dlId,
                attNo = attempt.attNo,
                result = result,
                netBytes = netBytes.coerceAtLeast(0L),
                durMs = durMs,
                failure = failure,
            )
        )
    }

    /**
     * Recovers zombie tasks left in RUNNING/QUEUED/PENDING state after a process death.
     *
     * Guarded by [reconcileDone] so it executes **at most once per cold start**;
     * Splash screen re-entry (pull-to-refresh) is therefore harmless.
     */
    suspend fun reconcileZombieTasks() {
        if (!reconcileDone.compareAndSet(false, true)) return

        val staleTasks = mutableListOf<DownloadTaskEntity>()
        val results = mutableListOf<DownloadResultInfo>()
        val filesToDelete = mutableListOf<String>()
        val count = database.withTransaction {
            val stale = dao.getRunningOrPending()
            staleTasks += stale
            if (stale.isEmpty()) return@withTransaction 0
            for (row in stale) {
                val hasActiveAttempt = (row.status == DownloadStatus.RUNNING ||
                    row.status == DownloadStatus.VERIFYING) &&
                    row.attNo >= 1 && row.dlId.isNotEmpty()
                if (!hasActiveAttempt) continue
                if (row.cancelRequested) {
                    dao.deleteByKey(row.packId, row.platform)
                    filesToDelete += row.tempFilePath
                    results += row.toResultInfo(DownloadResultKind.ABORT, row.attNetBytes, null)
                } else {
                    results += row.toResultInfo(DownloadResultKind.INTERRUPTED, row.attNetBytes, null)
                }
            }
            dao.reconcileStaleRunning()
        }
        if (staleTasks.isEmpty()) return
        for (path in filesToDelete) {
            deleteDownloadTempFile(path, workspace.getDownloadsDir())
        }
        for (task in staleTasks) {
            scheduler.cancel(task.packId, task.platform)
        }
        telemetry.recordDownloadResults(results)
        log.info(
            "Reconciled {} zombie tasks -> PAUSED, cancelled {} WM works, emitted {} attempt events",
            count, staleTasks.size, results.size,
        )
    }

    private fun DownloadTaskEntity.toResultInfo(
        result: DownloadResultKind,
        netBytes: Long,
        durMs: Long?,
    ): DownloadResultInfo = DownloadResultInfo(
        pkg = packId,
        ver = targetVersion,
        platform = platform,
        dlId = dlId,
        attNo = attNo,
        result = result,
        netBytes = netBytes.coerceAtLeast(0L),
        durMs = durMs,
        failure = null,
    )

    // ── High-level operations ───────────────────────────────────────

    /**
     * Cancels a download task: stops the scheduler, deletes temp file, removes DB row.
     * A running attempt is marked for cancellation so the worker emits an `abort` event
     * and cleans up its own temp file.
     */
    suspend fun cancelAndCleanup(packId: String, platform: String) {
        val task = dao.getByKey(packId, platform)
        if (task == null) {
            scheduler.cancel(packId, platform)
            return
        }
        var current: DownloadTaskEntity = task
        var attempts = 0
        while (attempts < 3 &&
            (current.status == DownloadStatus.RUNNING || current.status == DownloadStatus.VERIFYING)
        ) {
            attempts += 1
            val marked = dao.markCancelRequested(
                packId,
                platform,
                current.workerUuid,
                current.attNo,
                System.currentTimeMillis(),
            )
            if (marked > 0) {
                scheduler.cancel(packId, platform)
                log.info("[{}] Cancel requested for active attempt, waiting for worker cleanup", packId)
                return
            }
            current = dao.getByKey(packId, platform) ?: run {
                scheduler.cancel(packId, platform)
                return
            }
        }
        if (current.status == DownloadStatus.RUNNING ||
            current.status == DownloadStatus.VERIFYING
        ) {
            scheduler.cancel(packId, platform)
            log.warn("[{}] Cancel ignored: active attempt ownership kept changing", packId)
            return
        }
        scheduler.cancel(packId, platform)
        val deleted = deleteDownloadTempFile(current.tempFilePath, workspace.getDownloadsDir())
        dao.deleteByKey(packId, platform)
        log.info(
            "[{}] Task cancelled and cleaned up (was {}, tempDeleted={})",
            packId, current.status, deleted,
        )
        // Freed a concurrency slot — let waiting PENDING tasks fill it
        scheduler.drainQueue()
    }

    /**
     * Pauses a download task: cancels the scheduler so the coroutine is cancelled,
     * then unconditionally marks the task as PAUSED in DB.
     */
    suspend fun pauseTask(packId: String, platform: String) {
        val task = dao.getByKey(packId, platform)
        log.debug("pauseTask({}, {}): currentStatus={}", packId, platform, task?.status)
        scheduler.cancel(packId, platform)
        dao.forceMarkPaused(packId, platform)
        // Freed a concurrency slot — let waiting PENDING tasks fill it
        scheduler.drainQueue()
    }

    /**
     * Resumes a paused or failed task by re-marking it as PENDING and
     * triggering the scheduler queue drain.
     */
    suspend fun resumeTask(packId: String, platform: String) {
        val task = dao.getByKey(packId, platform)
        if (task == null) {
            log.warn("resumeTask({}, {}): task not found in DB", packId, platform)
            return
        }
        if (task.status != DownloadStatus.PAUSED && task.status != DownloadStatus.FAILED) {
            log.debug("[{}] resumeTask ignored: status={} (not PAUSED/FAILED)", packId, task.status)
            return
        }
        log.info(
            "resumeTask({}, {}): {} -> PENDING, downloaded={}/{}",
            packId, platform, task.status, task.downloadedBytes, task.totalBytes,
        )
        dao.updateStatus(packId, platform, DownloadStatus.PENDING)
        scheduler.schedule(packId, platform)
    }

    // ── External-install reconciliation ────────────────────────────

    /**
     * Called from Library refresh: if a download task is active for the **exact same
     * version** that is already installed on disk, the download is redundant and
     * should be cancelled (without deleting the installed file).
     *
     * Only tasks in PENDING / QUEUED / RUNNING / PAUSED are eligible; VERIFYING
     * means the download is completing and should not be interrupted.
     */
    suspend fun reconcileExternallyInstalled(inventory: LocalInventory) {
        val tasks = dao.getAll()
        val cancellableStatuses = setOf(
            DownloadStatus.PENDING, DownloadStatus.QUEUED,
            DownloadStatus.RUNNING, DownloadStatus.PAUSED,
        )
        for (@Suppress("DestructuringDeclaration") task in tasks) {
            if (task.status !in cancellableStatuses) continue
            val gp = GamePlatform.fromApiName(task.platform) ?: continue
            val key = PackPlatformKey(task.packId, gp)
            val installed = inventory.activeVersions[key] ?: continue
            val targetVersion = try { Version(task.targetVersion) } catch (_: Exception) { continue }
            if (installed.version == targetVersion) {
                log.info(
                    "[{}] Same version {} already installed externally, cancelling redundant download (was {})",
                    task.packId, task.targetVersion, task.status,
                )
                cancelAndCleanup(task.packId, task.platform)
            }
        }
    }
}
