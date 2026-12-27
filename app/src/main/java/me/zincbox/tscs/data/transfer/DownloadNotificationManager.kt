package me.zincbox.tscs.data.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import me.zincbox.tscs.MainActivity
import me.zincbox.tscs.R
import me.zincbox.tscs.core.database.DownloadTaskEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Creates and manages download progress / completion / failure notifications.
 *
 * **FGS progress notifications** use a per-task ID derived from [notificationIdFor].
 * **Result notifications** (completed / failed) use the tag-based [notifyResult] API
 * with a fixed [RESULT_NOTIF_ID] so they are physically isolated from the FGS
 * notification and are not cleared when WorkManager stops the foreground service.
 */
@Singleton
class DownloadNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /**
     * Derives a stable notification ID from (packId, platform).
     * Guarantees the result is in the range `[1000, 100999]` — never 0 or negative.
     */
    fun notificationIdFor(packId: String, platform: String): Int =
        ("$packId:$platform".hashCode() and 0x7FFFFFFF) % 100_000 + 1000

    /** Builds a progress notification for the foreground service. */
    fun buildProgressNotification(task: DownloadTaskEntity): Notification {
        val progress = if (task.totalBytes > 0) {
            (task.downloadedBytes * 100 / task.totalBytes).toInt()
        } else 0
        val indeterminate = task.totalBytes <= 0

        val speedText = if (task.speedBytesPerSec > 0) {
            formatSpeed(task.speedBytesPerSec)
        } else ""

        val sizeText = if (task.totalBytes > 0) {
            "${formatBytes(task.downloadedBytes)} / ${formatBytes(task.totalBytes)}"
        } else {
            formatBytes(task.downloadedBytes)
        }

        val contentText = listOfNotNull(sizeText, speedText.ifEmpty { null }).joinToString(" · ")

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(task.titleLo.ifBlank { task.titleEn }.ifBlank { task.packId })
            .setContentText(contentText)
            .setProgress(100, progress, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(launcherPendingIntent())
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    /** Builds a "download complete" notification. For HL adds an import hint. */
    fun buildCompletedNotification(task: DownloadTaskEntity): Notification {
        val subtitle = if (task.platform == "hmmsimlegacy") {
            context.getString(R.string.transfer_notification_complete_hmmsim_legacy)
        } else {
            context.getString(R.string.transfer_notification_complete)
        }

        return NotificationCompat.Builder(context, RESULT_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(task.titleLo.ifBlank { task.titleEn }.ifBlank { task.packId })
            .setContentText(subtitle)
            .setAutoCancel(true)
            .setContentIntent(launcherPendingIntent())
            .build()
    }

    /** Builds a "download failed" notification with the error message. */
    fun buildFailedNotification(task: DownloadTaskEntity): Notification {
        val errorText = task.errorMessage ?: context.getString(R.string.transfer_notification_failed)

        return NotificationCompat.Builder(context, RESULT_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(task.titleLo.ifBlank { task.titleEn }.ifBlank { task.packId })
            .setContentText(errorText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(errorText))
            .setAutoCancel(true)
            .setContentIntent(launcherPendingIntent())
            .build()
    }

    /** Posts a notification via the system [NotificationManager]. */
    fun notify(id: Int, notification: Notification) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(id, notification)
    }

    /**
     * Posts a result notification using the tag-based API.
     * The fixed [RESULT_NOTIF_ID] combined with a unique tag ensures these
     * notifications are never confused with the FGS progress notification.
     */
    fun notifyResult(packId: String, platform: String, notification: Notification) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // This method is only called after the current attempt has committed a terminal
        // success/failure, so it owns the shared progress notification. Clear the manual
        // progress notification that can remain when setForeground failed, then post the
        // independently tagged result notification.
        nm.cancel(notificationIdFor(packId, platform))
        nm.notify("download_result:$packId:$platform", RESULT_NOTIF_ID, notification)
    }

    /** Cancels a progress notification by ID. */
    fun cancel(id: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(id)
    }

    /** Cancels a previous result notification (e.g. old failure) for this task. */
    fun cancelResult(packId: String, platform: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel("download_result:$packId:$platform", RESULT_NOTIF_ID)
    }

    private fun launcherPendingIntent(): PendingIntent =
        PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        const val CHANNEL_ID = "download_channel"
        const val RESULT_CHANNEL_ID = "download_result_channel"
        private const val RESULT_NOTIF_ID = 2001

        /** Must be called once during [android.app.Application.onCreate]. */
        fun createNotificationChannel(context: Context) {
            val progressChannel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.transfer_channel_progress_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.transfer_channel_progress_desc)
                setShowBadge(false)
            }
            val resultChannel = NotificationChannel(
                RESULT_CHANNEL_ID,
                context.getString(R.string.transfer_channel_result_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.transfer_channel_result_desc)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannels(listOf(progressChannel, resultChannel))
        }

        private fun formatBytes(bytes: Long): String = when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
            bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
            else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
        }

        private fun formatSpeed(bytesPerSec: Long): String =
            "${formatBytes(bytesPerSec)}/s"
    }
}
