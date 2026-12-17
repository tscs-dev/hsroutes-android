package me.zincbox.tscs.data.transfer

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import me.zincbox.tscs.core.common.AppLogger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Routes download tasks to WorkManager [PackDownloadWorker] with foreground service.
 */
@Singleton
class DownloadScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val logger: AppLogger,
) {
    /**
     * Schedules a background download for the given `(packId, platform)`.
     * The corresponding [me.zincbox.tscs.core.database.DownloadTaskEntity]
     * must already be persisted in Room.
     */
    fun schedule(packId: String, platform: String) {
        val wn = workName(packId, platform)
        logger.debug(TAG, "schedule($packId, $platform): workName=$wn")

        val request = OneTimeWorkRequestBuilder<PackDownloadWorker>()
            .setInputData(workDataOf(
                KEY_PACK_ID to packId,
                KEY_PLATFORM to platform,
            ))
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            wn,
            ExistingWorkPolicy.REPLACE,
            request,
        )
        logger.info(TAG, "Scheduled WorkManager for $packId ($platform), workName=$wn")
    }

    /** Cancels any running or pending download for `(packId, platform)`. */
    fun cancel(packId: String, platform: String) {
        val wn = workName(packId, platform)
        logger.debug(TAG, "cancel($packId, $platform): cancelling WorkManager work '$wn'")
        WorkManager.getInstance(context).cancelUniqueWork(wn)
        logger.info(TAG, "Cancelled download: $packId ($platform)")
    }

    private fun workName(packId: String, platform: String): String =
        "download:$packId:$platform"

    companion object {
        private const val TAG = "DownloadScheduler"
        const val KEY_PACK_ID = "packId"
        const val KEY_PLATFORM = "platform"
    }
}
