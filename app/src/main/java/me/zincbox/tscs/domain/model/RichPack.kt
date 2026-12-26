package me.zincbox.tscs.domain.model

import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.storage.ParsedLocalFile
import me.zincbox.tscs.data.dto.CatalogPackageDto
import me.zincbox.tscs.data.dto.UgcPopEntry
import me.zincbox.tscs.data.dto.UploaderDto

/**
 * Unified view model combining remote catalog data, local inventory state,
 * and download queue state for a single package. Used by both Explore and Library screens.
 */
data class RichPack(
    val catalog: CatalogPackageDto,
    val uploader: UploaderDto?,
    val ugcPop: UgcPopEntry?,
    val platformStates: Map<GamePlatform, PlatformLocalState>,
) {
    /** True if at least one platform has a newer remote version than local. */
    val hasAnyUpdate: Boolean
        get() = platformStates.values.any { it.hasUpdate }

    /** True if at least one platform has a local file installed. */
    val hasAnyInstalled: Boolean
        get() = platformStates.values.any { it.installedVersion != null }
}

/**
 * Per-platform local state for a package: combines remote version info,
 * local installed version, download task progress, and related files.
 */
data class PlatformLocalState(
    val installedVersion: Version?,
    val latestRemoteVersion: String?,
    val remoteSize: String?,
    val hasUpdate: Boolean,
    val downloadTask: DownloadTaskState?,
    val localFiles: List<ParsedLocalFile.ManagedBcs>,
    val switchedRoutes: List<ParsedLocalFile.SwitchedRoute>,
    val isDelisted: Boolean = false,
)

/**
 * Info for a BCS-managed pack that exists locally but is no longer
 * in the remote catalog (delisted / taken down).
 */
data class DelistedPackInfo(
    val packId: String,
    val platform: GamePlatform,
    val version: Version,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val file: java.io.File,
)
