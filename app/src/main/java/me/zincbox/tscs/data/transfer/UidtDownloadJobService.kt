package me.zincbox.tscs.data.transfer

import android.app.job.JobParameters
import android.app.job.JobService
import android.os.Build
import androidx.annotation.RequiresApi
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.data.repository.DownloadRepository
import javax.inject.Inject

/**
 * User-Initiated Data Transfer (UIDT) [JobService] for Android 14+ (API 34).
 *
 * Each job handles a single `(packId, platform)` download task. The notification
 * is set immediately via [setNotification] with [JOB_END_NOTIFICATION_POLICY_DETACH]
 * so it persists after the job completes (showing success/failure state).
 *
 * Hilt injects [PackTransferExecutor] and [DownloadNotificationManager] for the
 * actual transfer execution and notification management.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) // API 34
@AndroidEntryPoint
class UidtDownloadJobService : JobService() {

    @Inject lateinit var executor: PackTransferExecutor
    @Inject lateinit var notificationManager: DownloadNotificationManager
    @Inject lateinit var downloadRepo: DownloadRepository
    @Inject lateinit var logger: AppLogger

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runningJobs = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val packId = params.extras.getString(DownloadScheduler.KEY_PACK_ID) ?: return false
        val platform = params.extras.getString(DownloadScheduler.KEY_PLATFORM) ?: return false

        val notifId = notificationManager.notificationIdFor(packId, platform)

        // Build an initial indeterminate notification
        val initialNotif = notificationManager.buildProgressNotification(
            dummyTaskForNotification(packId, platform),
        )

        setNotification(
            params,
            notifId,
            initialNotif,
            JOB_END_NOTIFICATION_POLICY_DETACH,
        )

        val job = serviceScope.launch {
            val result = executor.execute(packId, platform)
            val needsReschedule = result is TransferResult.Failed
            jobFinished(params, needsReschedule)
        }

        runningJobs[params.jobId] = job
        logger.info(TAG, "UIDT job started: $packId ($platform), jobId=${params.jobId}")
        return true // async work in progress
    }

    override fun onStopJob(params: JobParameters): Boolean {
        val packId = params.extras.getString(DownloadScheduler.KEY_PACK_ID)
        val platform = params.extras.getString(DownloadScheduler.KEY_PLATFORM)

        // Cancel the coroutine — PackTransferExecutor will detect cancellation and
        // set status to PAUSED, ensuring the .part file is synced for future resume.
        runningJobs.remove(params.jobId)?.cancel()

        if (packId != null && platform != null) {
            logger.info(TAG, "UIDT job stopped by system: $packId ($platform)")
            // Mark as paused in DB (best-effort; executor may have already done this)
            serviceScope.launch {
                val task = downloadRepo.getByKey(packId, platform)
                if (task != null && task.status == DownloadStatus.RUNNING) {
                    downloadRepo.update(task.copy(
                        status = DownloadStatus.PAUSED,
                        updatedAtMillis = System.currentTimeMillis(),
                    ))
                }
            }
        }

        return true // allow rescheduling
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    /**
     * Creates a minimal task representation for the initial notification
     * before the actual download starts streaming.
     */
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
        private const val TAG = "UidtJobService"
    }
}
