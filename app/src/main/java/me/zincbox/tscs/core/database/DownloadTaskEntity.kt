package me.zincbox.tscs.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity

/** Tracks active and completed download tasks. Composite PK: (packId, platform). */
@Entity(tableName = "download_tasks", primaryKeys = ["packId", "platform"])
data class DownloadTaskEntity(
    val packId: String,
    val platform: String,
    val authorEmail: String,
    val targetVersion: String,
    val installMode: InstallMode = InstallMode.INSTALL,
    val titleLo: String,
    val titleEn: String,
    val thumbnailUrl: String,
    val entryDownloadUrl: String,
    val referer: String,
    val cookie: String? = null,
    val userAgentOverride: String? = null,
    val throttleValue: Int = 0,
    val tempFilePath: String,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etag: String? = null,
    val status: DownloadStatus = DownloadStatus.PENDING,
    val errorMessage: String? = null,
    val retryable: Boolean = true,
    /** Identifies which Worker execution owns this task; used for conditional DB writes. */
    val workerUuid: String? = null,
    @ColumnInfo(defaultValue = "''")
    val dlId: String = "",
    @ColumnInfo(defaultValue = "0")
    val attNo: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val attNetBytes: Long = 0L,
    @ColumnInfo(defaultValue = "0")
    val cancelRequested: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

enum class DownloadStatus {
    PENDING,
    /** Worker has been enqueued in WorkManager but has not yet called [me.zincbox.tscs.data.repository.DownloadRepository.beginAttempt]. */
    QUEUED,
    RUNNING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED,
}

/** How the downloaded pack should be deployed relative to any existing installation. */
enum class InstallMode {
    /** Fresh install — no prior version exists for this (packId, platform). */
    INSTALL,
    /** Update — replace the existing version with a newer one. */
    UPDATE,
    /** Version change — replace the existing version with a different (possibly older) one. */
    CHANGE_VERSION,
}
