package me.zincbox.tscs.data.transfer

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.database.DownloadTaskDao
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Scheduler-level concurrency control for download tasks.
 *
 * At most [MAX_CONCURRENT] WorkManager workers run simultaneously.
 * Tasks beyond the limit stay in `PENDING` state in Room and are
 * consumed via [drainQueue] when a slot becomes available.
 */
@Singleton
class DownloadScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: DownloadTaskDao,
    private val logger: AppLogger,
) {
    private val drainMutex = Mutex()

    /**
     * Triggers the queue drain.  Called after a task is persisted as PENDING
     * (from ViewModel / Repository) or after a Worker completes.
     */
    suspend fun schedule(packId: String, platform: String) {
        logger.debug(TAG, "schedule($packId, $platform): draining queue")
        drainQueue()
    }

    /**
     * Looks for PENDING tasks and enqueues Workers up to [MAX_CONCURRENT].
     * Safe to call from any coroutine context (performs Room IO internally).
     */
    suspend fun drainQueue() {
        drainMutex.withLock {
            val activeCount = dao.countActive()
            val slotsAvailable = MAX_CONCURRENT - activeCount
            if (slotsAvailable <= 0) {
                logger.debug(TAG, "drainQueue: no slots available (active=$activeCount)")
                return
            }
            val pending = dao.getOldestPending(limit = slotsAvailable)
            if (pending.isEmpty()) {
                logger.debug(TAG, "drainQueue: no pending tasks")
                return
            }
            for (task in pending) {
                val queued = dao.markQueued(task.packId, task.platform)
                if (queued > 0) {
                    enqueueWorker(task)
                    logger.info(TAG, "drainQueue: enqueued ${task.packId} (${task.platform})")
                }
            }
        }
    }

    /** Cancels any running or pending download for `(packId, platform)`. */
    fun cancel(packId: String, platform: String) {
        val wn = workName(packId, platform)
        logger.debug(TAG, "cancel($packId, $platform): cancelling WorkManager work '$wn'")
        WorkManager.getInstance(context).cancelUniqueWork(wn)
        logger.info(TAG, "Cancelled download: $packId ($platform)")
    }

    private fun enqueueWorker(task: me.zincbox.tscs.core.database.DownloadTaskEntity) {
        val wn = workName(task.packId, task.platform)
        val request = OneTimeWorkRequestBuilder<PackDownloadWorker>()
            .setInputData(workDataOf(
                KEY_PACK_ID to task.packId,
                KEY_PLATFORM to task.platform,
                KEY_TITLE to task.titleLo.ifBlank { task.titleEn }.ifBlank { task.packId },
            ))
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            wn,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    private fun workName(packId: String, platform: String): String =
        "download:$packId:$platform"

    companion object {
        private const val TAG = "DownloadScheduler"
        const val MAX_CONCURRENT = 2
        const val KEY_PACK_ID = "packId"
        const val KEY_PLATFORM = "platform"
        const val KEY_TITLE = "title"
    }
}
