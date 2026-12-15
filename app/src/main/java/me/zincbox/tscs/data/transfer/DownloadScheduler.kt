package me.zincbox.tscs.data.transfer

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.annotation.RequiresApi
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import me.zincbox.tscs.core.common.AppLogger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Routes download tasks to the appropriate system host:
 * - **API 34+**: User-Initiated Data Transfer (UIDT) via [UidtDownloadJobService].
 * - **API 26–33**: WorkManager [PackDownloadWorker] with foreground service.
 *
 * Falls back to WorkManager on API 34+ if the UIDT job cannot be scheduled
 * (e.g. app is not in the foreground at that moment).
 */
@Singleton
class DownloadScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val logger: AppLogger,
) {
    /**
     * Schedules a background download for the given `(packId, platform)`.
     * The corresponding [me.zincbox.tscs.core.database.DownloadTaskEntity] must already be persisted in Room.
     */
    fun schedule(packId: String, platform: String) {
        logger.debug(TAG, "schedule($packId, $platform) on API ${Build.VERSION.SDK_INT}")
//        if (Build.VERSION.SDK_INT >= 34) {
//            try {
//                scheduleUidt(packId, platform)
//                logger.info(TAG, "Scheduled UIDT job for $packId ($platform), jobId=${jobIdFor(packId, platform)}")
//                return
//            } catch (e: Exception) {
//                logger.warn(TAG, "UIDT scheduling failed (${e::class.simpleName}: ${e.message}), falling back to WorkManager")
//            }
//        }
        scheduleWorkManager(packId, platform)
        logger.info(TAG, "Scheduled WorkManager for $packId ($platform), workName=${workName(packId, platform)}, policy=REPLACE")
    }

    /** Cancels any running or pending download for `(packId, platform)`. */
    fun cancel(packId: String, platform: String) {
        val wn = workName(packId, platform)
        logger.debug(TAG, "cancel($packId, $platform): cancelling WorkManager work '$wn'")
        WorkManager.getInstance(context).cancelUniqueWork(wn)

        if (Build.VERSION.SDK_INT >= 34) {
            val jobId = jobIdFor(packId, platform)
            logger.debug(TAG, "cancel($packId, $platform): cancelling UIDT jobId=$jobId")
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            scheduler.cancel(jobId)
        }

        logger.info(TAG, "Cancelled download: $packId ($platform)")
    }

    // ── UIDT (API 34+) ───────────────────────────────────────────

    @RequiresApi(34)
    private fun scheduleUidt(packId: String, platform: String) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        val jobId = jobIdFor(packId, platform)
        val extras = PersistableBundle().apply {
            putString(KEY_PACK_ID, packId)
            putString(KEY_PLATFORM, platform)
        }

        val jobInfo = JobInfo.Builder(jobId, ComponentName(context, UidtDownloadJobService::class.java))
            .setUserInitiated(true)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setExtras(extras)
            .setEstimatedNetworkBytes(JobInfo.NETWORK_BYTES_UNKNOWN.toLong(), 0L)
            .build()

        val result = scheduler.schedule(jobInfo)
        if (result != JobScheduler.RESULT_SUCCESS) {
            throw RuntimeException("JobScheduler.schedule returned $result")
        }
    }

    // ── WorkManager (API 26-33, or UIDT fallback) ─────────────────

    private fun scheduleWorkManager(packId: String, platform: String) {
        val request = OneTimeWorkRequestBuilder<PackDownloadWorker>()
            .setInputData(workDataOf(
                KEY_PACK_ID to packId,
                KEY_PLATFORM to platform,
            ))
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            workName(packId, platform),
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    // ── Helpers ────────────────────────────────────────────────────

    /** Stable JobScheduler job ID derived from (packId, platform). */
    private fun jobIdFor(packId: String, platform: String): Int =
        abs("uidt:$packId:$platform".hashCode())

    private fun workName(packId: String, platform: String): String =
        "download:$packId:$platform"

    companion object {
        private const val TAG = "DownloadScheduler"
        const val KEY_PACK_ID = "packId"
        const val KEY_PLATFORM = "platform"
    }
}
