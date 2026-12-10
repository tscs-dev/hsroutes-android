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
import me.zincbox.tscs.core.common.AppLogger

/**
 * WorkManager [CoroutineWorker] for download tasks on Android 8.0–13 (API 26–33),
 * or as a fallback when UIDT scheduling fails on API 34+.
 *
 * Runs as a foreground service with `FOREGROUND_SERVICE_TYPE_DATA_SYNC` on
 * API 29+ to prevent the system from killing the process during large transfers.
 */
@HiltWorker
class PackDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val executor: PackTransferExecutor,
    private val notificationManager: DownloadNotificationManager,
    private val logger: AppLogger,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val packId = inputData.getString(DownloadScheduler.KEY_PACK_ID) ?: return Result.failure()
        val platform = inputData.getString(DownloadScheduler.KEY_PLATFORM) ?: return Result.failure()

        logger.info(TAG, "WorkManager doWork: $packId ($platform)")

        // Promote to foreground with a progress notification
        try {
            setForeground(createForegroundInfo(packId, platform))
        } catch (e: Exception) {
            logger.warn(TAG, "setForeground failed (may be in background): ${e.message}")
            // Continue anyway — the download can still proceed without FGS in some cases
        }

        return when (executor.execute(packId, platform)) {
            is TransferResult.Success -> {
                logger.info(TAG, "WorkManager completed: $packId ($platform)")
                Result.success()
            }
            is TransferResult.Paused -> {
                logger.info(TAG, "WorkManager paused: $packId ($platform)")
                Result.retry()
            }
            is TransferResult.Failed -> {
                logger.error(TAG, "WorkManager failed: $packId ($platform)")
                Result.failure()
            }
        }
    }

    // Note: CoroutineWorker.onStopped() is final. Cancellation is handled
    // by the coroutine scope — when the system stops this worker, the
    // doWork coroutine is cancelled, and PackTransferExecutor detects
    // cancellation via coroutineContext.isActive and sets PAUSED status.

    private fun createForegroundInfo(packId: String, platform: String): ForegroundInfo {
        val notifId = notificationManager.notificationIdFor(packId, platform)
        val notification = notificationManager.buildProgressNotification(
            dummyTaskForNotification(packId, platform),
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
    ) = me.zincbox.tscs.core.database.DownloadTaskEntity(
        packId = packId,
        platform = platform,
        authorEmail = "",
        targetVersion = "",
        isUpdate = false,
        titleLo = packId,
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
