package me.zincbox.tscs.data.repository

import kotlinx.coroutines.flow.Flow
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.database.DownloadTaskDao
import me.zincbox.tscs.core.database.DownloadTaskEntity
import me.zincbox.tscs.data.transfer.DownloadScheduler
import me.zincbox.tscs.domain.model.LocalInventory
import me.zincbox.tscs.domain.model.PackPlatformKey
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** Thin wrapper around [DownloadTaskDao] for the data layer boundary. */
@Singleton
class DownloadRepository @Inject constructor(
    private val dao: DownloadTaskDao,
    private val scheduler: DownloadScheduler,
    private val logger: AppLogger,
) {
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
        packId: String,
        platform: String,
        status: DownloadStatus,
        downloadedBytes: Long,
        totalBytes: Long,
        speed: Long,
    ) = dao.updateProgress(packId, platform, status, downloadedBytes, totalBytes, speed, System.currentTimeMillis())

    suspend fun updateEtag(packId: String, platform: String, etag: String) =
        dao.updateEtag(packId, platform, etag)

    suspend fun updateStatus(packId: String, platform: String, status: DownloadStatus, errorMessage: String? = null) =
        dao.updateStatus(packId, platform, status, errorMessage)

    // ── Targeted state transitions ──────────────────────────────────

    /**
     * Atomically claim a task for execution.
     * [workerUuid] is recorded so subsequent writes can be guarded against stale workers.
     */
    suspend fun claimRunning(packId: String, platform: String, workerUuid: String): Boolean =
        dao.claimRunning(packId, platform, workerUuid) > 0

    suspend fun markVerifying(packId: String, platform: String) =
        dao.markVerifying(packId, platform)

    /**
     * Worker-initiated pause: only succeeds if [workerUuid] still owns the task.
     * Returns the number of rows affected (0 = uuid mismatch or task deleted).
     */
    suspend fun markPaused(packId: String, platform: String, workerUuid: String): Int =
        dao.markPaused(packId, platform, workerUuid)

    /**
     * Worker-initiated failure: only succeeds if [workerUuid] still owns the task.
     */
    suspend fun markFailed(
        packId: String, platform: String, workerUuid: String,
        errorMessage: String?, retryable: Boolean,
    ): Int = dao.markFailed(packId, platform, workerUuid, errorMessage, retryable)

    /**
     * Recovers zombie tasks left in RUNNING/QUEUED/PENDING state after a process death.
     *
     * Guarded by [reconcileDone] so it executes **at most once per cold start**;
     * Splash screen re-entry (pull-to-refresh) is therefore harmless.
     *
     * Steps:
     * 1. Query all RUNNING/QUEUED/PENDING tasks.
     * 2. Batch-mark them PAUSED in Room.
     * 3. Cancel their WorkManager unique work so ForceStopRunnable cannot
     *    re-invoke the worker and fight with the PAUSED state.
     *
     * The user must tap "Resume" to restart the download (avoids silent data usage).
     */
    suspend fun reconcileZombieTasks() {
        if (!reconcileDone.compareAndSet(false, true)) return

        val staleTasks = dao.getRunningOrPending()
        if (staleTasks.isEmpty()) return

        val count = dao.reconcileStaleRunning()
        for (task in staleTasks) {
            scheduler.cancel(task.packId, task.platform)
        }
        logger.info(TAG, "Reconciled $count zombie tasks -> PAUSED, cancelled ${staleTasks.size} WM works")
    }

    // ── High-level operations ───────────────────────────────────────

    /**
     * Cancels a download task: stops the scheduler, deletes temp file, removes DB row.
     */
    suspend fun cancelAndCleanup(packId: String, platform: String) {
        logger.debug(TAG, "cancelAndCleanup($packId, $platform)")
        scheduler.cancel(packId, platform)
        val task = dao.getByKey(packId, platform)
        if (task == null) {
            logger.debug(TAG, "[$packId] No task in DB, nothing to clean up")
            return
        }
        val tempFile = File(task.tempFilePath)
        val deleted = tempFile.exists() && tempFile.delete()
        logger.debug(TAG, "[$packId] Temp file ${task.tempFilePath}: deleted=$deleted")
        dao.deleteByKey(packId, platform)
        logger.info(TAG, "[$packId] Task cancelled and cleaned up (was ${task.status})")
        // Freed a concurrency slot — let waiting PENDING tasks fill it
        scheduler.drainQueue()
    }

    /**
     * Pauses a download task: cancels the scheduler so the coroutine is cancelled,
     * then unconditionally marks the task as PAUSED in DB.
     */
    suspend fun pauseTask(packId: String, platform: String) {
        val task = dao.getByKey(packId, platform)
        logger.info(TAG, "pauseTask($packId, $platform): currentStatus=${task?.status}")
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
            logger.warn(TAG, "resumeTask($packId, $platform): task not found in DB")
            return
        }
        if (task.status != DownloadStatus.PAUSED && task.status != DownloadStatus.FAILED) {
            logger.debug(TAG, "[$packId] resumeTask ignored: status=${task.status} (not PAUSED/FAILED)")
            return
        }
        logger.info(TAG, "resumeTask($packId, $platform): ${task.status} -> PENDING, " +
            "downloaded=${task.downloadedBytes}/${task.totalBytes}")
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
        for (task in tasks) {
            if (task.status !in cancellableStatuses) continue
            val gp = GamePlatform.fromApiName(task.platform) ?: continue
            val key = PackPlatformKey(task.packId, gp)
            val installed = inventory.activeVersions[key] ?: continue
            val targetVersion = try { Version(task.targetVersion) } catch (_: Exception) { continue }
            if (installed.version == targetVersion) {
                logger.info(TAG, "[${task.packId}] Same version ${task.targetVersion} already installed " +
                    "externally, cancelling redundant download (was ${task.status})")
                cancelAndCleanup(task.packId, task.platform)
            }
        }
    }

    companion object {
        private const val TAG = "DownloadRepo"
    }
}
