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
import me.zincbox.tscs.core.common.AppSessionState
import me.zincbox.tscs.core.database.DownloadTaskEntity
import me.zincbox.tscs.core.database.InstallMode
import me.zincbox.tscs.core.log.AppLog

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
    private val appSessionState: AppSessionState,
) : CoroutineWorker(appContext, params) {
    private val log = AppLog.logger<PackDownloadWorker>()

    override suspend fun doWork(): Result {
        val packId = inputData.getString(DownloadScheduler.KEY_PACK_ID) ?: return Result.failure()
        val platform = inputData.getString(DownloadScheduler.KEY_PLATFORM) ?: return Result.failure()
        val title = inputData.getString(DownloadScheduler.KEY_TITLE) ?: packId
        val sessionToken = inputData.getString(DownloadScheduler.KEY_SESSION_TOKEN)
        if (sessionToken != appSessionState.sessionToken) {
            log.info("[{}] doWork skipped: stale work from previous process", packId)
            return Result.success()
        }

        log.info("doWork: {} ({}), runAttemptCount={}, id={}", packId, platform, runAttemptCount, id)

        // Promote to foreground with a progress notification
        try {
            setForeground(createForegroundInfo(packId, platform, title))
        } catch (e: Exception) {
            log.warn("[{}] setForeground failed", packId, e)
        }

        val result = try {
            executor.execute(packId, platform, id.toString())
        } finally {
            // Drain the scheduler queue so the next PENDING task can start, even if
            // this Worker was cancelled while claiming/running. Must use NonCancellable:
            // the coroutine context is already cancelled, and Room suspend calls would
            // immediately throw CancellationException, leaving PENDING tasks stuck.
            try {
                withContext(NonCancellable) {
                    scheduler.drainQueue()
                }
            } catch (e: Exception) {
                log.warn("[{}] drainQueue failed (non-fatal)", packId, e)
            }
        }

        return when (result) {
            is TransferResult.Success -> {
                log.debug("[{}] doWork result: SUCCESS", packId)
                Result.success()
            }
            is TransferResult.Paused -> {
                log.debug("[{}] doWork result: PAUSED", packId)
                Result.success()
            }
            is TransferResult.Failed -> {
                log.error("[{}] doWork result: FAILED ({})", packId, result.message)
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
}
