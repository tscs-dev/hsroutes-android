package me.zincbox.tscs.domain.model

import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.database.DownloadTaskEntity
import me.zincbox.tscs.core.database.InstallMode

/**
 * UI-friendly projection of a [DownloadTaskEntity] with computed properties.
 * Used by Library / Detail ViewModels to observe download progress.
 */
data class DownloadTaskState(
    val packId: String,
    val platform: GamePlatform,
    val targetVersion: String,
    val installMode: InstallMode,
    val titleLo: String,
    val titleEn: String,
    val thumbnailUrl: String,
    val status: DownloadStatus,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val errorMessage: String?,
    val retryable: Boolean = true,
) {
    /** 0.0 .. 1.0; 0.0 when total is unknown. */
    val progress: Float
        get() = if (totalBytes > 0) downloadedBytes.toFloat() / totalBytes else 0f
}

/** Maps a Room entity to the domain-layer download state. */
fun DownloadTaskEntity.toDomainState(): DownloadTaskState = DownloadTaskState(
    packId = packId,
    platform = GamePlatform.fromApiName(platform) ?: GamePlatform.HMMSIM,
    targetVersion = targetVersion,
    installMode = installMode,
    titleLo = titleLo,
    titleEn = titleEn,
    thumbnailUrl = thumbnailUrl,
    status = status,
    downloadedBytes = downloadedBytes,
    totalBytes = totalBytes,
    speedBytesPerSec = speedBytesPerSec,
    errorMessage = errorMessage,
    retryable = retryable,
)
