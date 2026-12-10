package me.zincbox.tscs.core.database

import androidx.room.Entity

/** Tracks active and completed download tasks. Composite PK: (packId, platform). */
@Entity(tableName = "download_tasks", primaryKeys = ["packId", "platform"])
data class DownloadTaskEntity(
    val packId: String,
    val platform: String,
    val authorEmail: String,
    val targetVersion: String,
    val isUpdate: Boolean,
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
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

enum class DownloadStatus {
    PENDING,
    RUNNING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED,
}
