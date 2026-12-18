package me.zincbox.tscs.core.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadTaskDao {

    @Query("SELECT * FROM download_tasks ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks ORDER BY createdAtMillis DESC")
    suspend fun getAll(): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE packId = :packId AND platform = :platform")
    suspend fun getByKey(packId: String, platform: String): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE packId = :packId AND platform = :platform")
    fun observeByKey(packId: String, platform: String): Flow<DownloadTaskEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: DownloadTaskEntity)

    @Update
    suspend fun update(task: DownloadTaskEntity)

    @Delete
    suspend fun delete(task: DownloadTaskEntity)

    @Query("DELETE FROM download_tasks WHERE packId = :packId AND platform = :platform")
    suspend fun deleteByKey(packId: String, platform: String)

    @Query(
        "UPDATE download_tasks SET status = :status, downloadedBytes = :downloadedBytes, " +
                "totalBytes = :totalBytes, speedBytesPerSec = :speed, updatedAtMillis = :now " +
                "WHERE packId = :packId AND platform = :platform"
    )
    suspend fun updateProgress(
        packId: String, platform: String,
        status: DownloadStatus, downloadedBytes: Long, totalBytes: Long, speed: Long, now: Long,
    )

    @Query("UPDATE download_tasks SET etag = :etag, updatedAtMillis = :now WHERE packId = :packId AND platform = :platform")
    suspend fun updateEtag(packId: String, platform: String, etag: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE download_tasks SET status = :status, errorMessage = :errorMessage, updatedAtMillis = :now WHERE packId = :packId AND platform = :platform")
    suspend fun updateStatus(packId: String, platform: String, status: DownloadStatus, errorMessage: String? = null, now: Long = System.currentTimeMillis())

    // ── Targeted state transitions (do NOT touch progress columns) ──

    /**
     * Conditional claim: atomically set status to RUNNING and record the
     * [workerUuid] only if the current status allows execution.
     * Returns the number of rows affected; 0 means the task was paused/cancelled
     * and the worker should exit quietly.
     */
    @Query(
        "UPDATE download_tasks SET status = 'RUNNING', workerUuid = :workerUuid, updatedAtMillis = :now " +
                "WHERE packId = :packId AND platform = :platform AND status IN ('PENDING', 'QUEUED', 'RUNNING')"
    )
    suspend fun claimRunning(
        packId: String, platform: String, workerUuid: String,
        now: Long = System.currentTimeMillis(),
    ): Int

    @Query("UPDATE download_tasks SET status = 'VERIFYING', updatedAtMillis = :now WHERE packId = :packId AND platform = :platform")
    suspend fun markVerifying(packId: String, platform: String, now: Long = System.currentTimeMillis())

    /**
     * Conditionally marks a task as PAUSED only if the [workerUuid] matches,
     * preventing a stale Worker from overwriting a newer execution's state.
     * Returns the number of rows affected (0 = uuid mismatch or row deleted).
     */
    @Query(
        "UPDATE download_tasks SET status = 'PAUSED', speedBytesPerSec = 0, updatedAtMillis = :now " +
                "WHERE packId = :packId AND platform = :platform AND workerUuid = :workerUuid"
    )
    suspend fun markPaused(
        packId: String, platform: String, workerUuid: String,
        now: Long = System.currentTimeMillis(),
    ): Int

    /** Unconditional pause used by [me.zincbox.tscs.data.repository.DownloadRepository.pauseTask] (user-initiated). */
    @Query(
        "UPDATE download_tasks SET status = 'PAUSED', speedBytesPerSec = 0, updatedAtMillis = :now " +
                "WHERE packId = :packId AND platform = :platform"
    )
    suspend fun forceMarkPaused(packId: String, platform: String, now: Long = System.currentTimeMillis())

    /**
     * Conditionally marks a task as FAILED only if the [workerUuid] matches.
     * Returns the number of rows affected.
     */
    @Query(
        "UPDATE download_tasks SET status = 'FAILED', errorMessage = :errorMessage, retryable = :retryable, " +
                "speedBytesPerSec = 0, updatedAtMillis = :now " +
                "WHERE packId = :packId AND platform = :platform AND workerUuid = :workerUuid"
    )
    suspend fun markFailed(
        packId: String, platform: String, workerUuid: String,
        errorMessage: String?, retryable: Boolean,
        now: Long = System.currentTimeMillis(),
    ): Int

    // ── Scheduler queue queries ──

    /** Counts tasks that are actively occupying a download slot. */
    @Query("SELECT COUNT(*) FROM download_tasks WHERE status IN ('QUEUED', 'RUNNING', 'VERIFYING')")
    suspend fun countActive(): Int

    /** Returns the oldest PENDING tasks (by creation time), up to [limit]. */
    @Query("SELECT * FROM download_tasks WHERE status = 'PENDING' ORDER BY createdAtMillis ASC LIMIT :limit")
    suspend fun getOldestPending(limit: Int): List<DownloadTaskEntity>

    /** Atomically moves a PENDING task to QUEUED (Worker about to be enqueued). */
    @Query(
        "UPDATE download_tasks SET status = 'QUEUED', updatedAtMillis = :now " +
                "WHERE packId = :packId AND platform = :platform AND status = 'PENDING'"
    )
    suspend fun markQueued(packId: String, platform: String, now: Long = System.currentTimeMillis()): Int

    /** Returns all tasks that should not survive a process death. */
    @Query("SELECT * FROM download_tasks WHERE status IN ('RUNNING', 'QUEUED', 'PENDING', 'VERIFYING')")
    suspend fun getRunningOrPending(): List<DownloadTaskEntity>

    /**
     * Batch-marks all in-flight tasks as PAUSED after a process death.
     * Covers RUNNING, QUEUED, PENDING, and VERIFYING — none of these can
     * make forward progress without an active Worker.
     * Returns the count of affected rows.
     */
    @Query(
        "UPDATE download_tasks SET status = 'PAUSED', speedBytesPerSec = 0, updatedAtMillis = :now " +
                "WHERE status IN ('RUNNING', 'QUEUED', 'PENDING', 'VERIFYING')"
    )
    suspend fun reconcileStaleRunning(now: Long = System.currentTimeMillis()): Int
}
