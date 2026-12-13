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
import kotlin.math.abs

/**
 * Creates and manages download progress / completion / failure notifications.
 *
 * Notification IDs are stable per `(packId, platform)` to allow in-place updates.
 */
@Singleton
class DownloadNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /** Derives a stable notification ID from (packId, platform). */
    fun notificationIdFor(packId: String, platform: String): Int =
        abs("$packId:$platform".hashCode())

    /** Builds a progress notification suitable for FGS or UIDT `setNotification`. */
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
            context.getString(R.string.download_complete_hl)
        } else {
            context.getString(R.string.download_complete)
        }

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(task.titleLo.ifBlank { task.titleEn }.ifBlank { task.packId })
            .setContentText(subtitle)
            .setAutoCancel(true)
            .setContentIntent(launcherPendingIntent())
            .build()
    }

    /** Builds a "download failed" notification with the error message. */
    fun buildFailedNotification(task: DownloadTaskEntity): Notification {
        val errorText = task.errorMessage ?: context.getString(R.string.download_failed_default)

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(task.titleLo.ifBlank { task.titleEn }.ifBlank { task.packId })
            .setContentText(errorText)
            .setAutoCancel(true)
            .setContentIntent(launcherPendingIntent())
            .build()
    }

    /** Posts a notification via the system [NotificationManager]. */
    fun notify(id: Int, notification: Notification) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(id, notification)
    }

    /** Cancels a notification by ID. */
    fun cancel(id: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(id)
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

        /** Must be called once during [android.app.Application.onCreate]. */
        fun createNotificationChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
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
