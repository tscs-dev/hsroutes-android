package me.zincbox.tscs.data.transfer

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.database.DownloadTaskEntity
import me.zincbox.tscs.core.database.InstallMode

/**
 * WorkManager [CoroutineWorker] that runs as a foreground service with
 * `FOREGROUND_SERVICE_TYPE_DATA_SYNC` (API 29+) to prevent the system
 * from killing the process during large transfers.
 *
 * Global concurrency is controlled at the [DownloadScheduler] level;
 * Workers are only enqueued when a slot is available.
 */
@HiltWorker
class PackDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val executor: PackTransferExecutor,
    private val scheduler: DownloadScheduler,
    private val notificationManager: DownloadNotificationManager,
    private val logger: AppLogger,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val packId = inputData.getString(DownloadScheduler.KEY_PACK_ID) ?: return Result.failure()
        val platform = inputData.getString(DownloadScheduler.KEY_PLATFORM) ?: return Result.failure()
        val title = inputData.getString(DownloadScheduler.KEY_TITLE) ?: packId

        logger.info(TAG, "doWork: $packId ($platform), runAttemptCount=$runAttemptCount, id=$id")

        // Promote to foreground with a progress notification
        try {
            setForeground(createForegroundInfo(packId, platform, title))
            logger.debug(TAG, "[$packId] setForeground succeeded")
        } catch (e: Exception) {
            logger.warn(TAG, "[$packId] setForeground failed (${e::class.simpleName}): ${e.message}")
        }

        val result = executor.execute(packId, platform, id.toString())

        // Drain the scheduler queue so the next PENDING task can start.
        // Must use NonCancellable: when this Worker was cancelled (user pause / system stop),
        // the coroutine context is already cancelled, and Room suspend calls would
        // immediately throw CancellationException, leaving PENDING tasks stuck.
        try {
            withContext(NonCancellable) {
                scheduler.drainQueue()
            }
        } catch (e: Exception) {
            logger.warn(TAG, "[$packId] drainQueue failed (non-fatal): ${e.message}")
        }

        return when (result) {
            is TransferResult.Success -> {
                logger.info(TAG, "[$packId] doWork result: SUCCESS")
                Result.success()
            }
            is TransferResult.Paused -> {
                logger.info(TAG, "[$packId] doWork result: PAUSED -> Result.success()")
                Result.success()
            }
            is TransferResult.Failed -> {
                logger.error(TAG, "[$packId] doWork result: FAILED(${result.message}) -> Result.failure()")
                Result.failure()
            }
        }
    }

    // Note: CoroutineWorker.onStopped() is final. Cancellation is handled
    // by the coroutine scope — when the system stops this worker, the
    // doWork coroutine is cancelled, and PackTransferExecutor detects
    // cancellation via coroutineContext.isActive and sets PAUSED status.

    private fun createForegroundInfo(packId: String, platform: String, title: String): ForegroundInfo {
        val notifId = notificationManager.notificationIdFor(packId, platform)
        val notification = notificationManager.buildProgressNotification(
            dummyTaskForNotification(packId, platform, title),
        )

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notifId, notification)
        }
    }

    private fun dummyTaskForNotification(
        packId: String,
        platform: String,
        title: String,
    ) = DownloadTaskEntity(
        packId = packId,
        platform = platform,
        authorEmail = "",
        targetVersion = "",
        installMode = InstallMode.INSTALL,
        titleLo = title,
        titleEn = "",
        thumbnailUrl = "",
        entryDownloadUrl = "",
        referer = "",
        tempFilePath = "",
    )

    companion object {
        private const val TAG = "DownloadWorker"
    }
}
