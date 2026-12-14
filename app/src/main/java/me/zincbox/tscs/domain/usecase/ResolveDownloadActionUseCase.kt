package me.zincbox.tscs.domain.usecase

import kotlinx.coroutines.flow.first
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.StoragePermissionHelper
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.database.InstallMode
import me.zincbox.tscs.data.dto.CatalogPackageDto
import me.zincbox.tscs.data.dto.PackFileDto
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.domain.model.EnqueueParams
import me.zincbox.tscs.domain.model.PackPlatformKey
import me.zincbox.tscs.domain.model.PreDownloadAction
import me.zincbox.tscs.domain.model.WebSheetMode
import javax.inject.Inject

/**
 * Pre-download routing state machine (general-plan §7.1).
 *
 * Given a target `(pack, platform, file)`, determines whether to:
 * - Directly enqueue a download task
 * - Show a WebView bottom-sheet (source selection / guided / autoOpen / forceView)
 * - Open the homepage in a browse-only sheet (noFile)
 * - Block the download because a different version is already installed
 *
 * @throws StorageNotGrantedException if external storage permission is missing.
 */
class ResolveDownloadActionUseCase @Inject constructor(
    private val inventoryManager: HmmsimInventoryManager,
    private val catalogRepo: CatalogRepository,
    private val prefs: AppPreferencesDataSource,
    private val permissionHelper: StoragePermissionHelper,
) {

    /**
     * Variant that accepts an explicit `autoOpen` flag (from [me.zincbox.tscs.data.dto.PackDetailResponse]).
     * This is the full-featured version called from the detail page.
     */
    suspend fun resolveWithDetailFlags(
        pack: CatalogPackageDto,
        file: PackFileDto,
        platform: GamePlatform,
        installMode: InstallMode,
        autoOpen: Boolean,
        homepage: String = "",
    ): PreDownloadAction {
        if (!permissionHelper.hasPermission()) {
            throw StorageNotGrantedException()
        }

        if (installMode == InstallMode.INSTALL) {
            val key = PackPlatformKey(pack.identifier, platform)
            val active = inventoryManager.inventory.value.activeVersions[key]
            if (active != null) {
                val devSpec = catalogRepo.state.value.devSpec
                return PreDownloadAction.ConfirmVersionChange(
                    packId = pack.identifier,
                    platform = platform,
                    installedVersion = active.version,
                    targetVersion = file.version,
                    params = EnqueueParams(
                        packId = pack.identifier,
                        platform = platform,
                        authorEmail = pack.uploader,
                        targetVersion = file.version,
                        installMode = InstallMode.CHANGE_VERSION,
                        titleLo = pack.nameLo,
                        titleEn = pack.nameEn,
                        thumbnailUrl = pack.thumbnail,
                        entryDownloadUrl = file.fileUrl,
                        referer = file.referer,
                        throttleValue = devSpec.throttleValue,
                    ),
                )
            }
        }

        val devSpec = catalogRepo.state.value.devSpec
        val params = EnqueueParams(
            packId = pack.identifier,
            platform = platform,
            authorEmail = pack.uploader,
            targetVersion = file.version,
            installMode = installMode,
            titleLo = pack.nameLo,
            titleEn = pack.nameEn,
            thumbnailUrl = pack.thumbnail,
            entryDownloadUrl = file.fileUrl,
            referer = file.referer,
            throttleValue = devSpec.throttleValue,
        )

        // noFile
        if (file.noFile) {
            return PreDownloadAction.BrowseOnly(homepage.ifBlank { file.fileUrl })
        }

        // sourceChoose
        val userChooseSource = prefs.chooseSource.first()
        if (file.sourceChoose && userChooseSource) {
            return PreDownloadAction.ShowWebSheet(
                url = buildSourceChooseUrl(file.fileUrl),
                mode = WebSheetMode.SOURCE_CHOOSE,
                params = params,
                showContinueButton = false,
            )
        }

        // guidedDownload
        if (file.guidedDownload) {
            return PreDownloadAction.ShowWebSheet(
                url = file.fileUrl.ifBlank { homepage },
                mode = WebSheetMode.GUIDED_DOWNLOAD,
                params = params,
                showContinueButton = false,
            )
        }

        // autoOpen + forceView
        if (autoOpen && file.forceView) {
            return PreDownloadAction.ShowWebSheet(
                url = homepage.ifBlank { file.fileUrl },
                mode = WebSheetMode.FORCE_VIEW,
                params = params,
                showContinueButton = false,
            )
        }

        // autoOpen only
        if (autoOpen) {
            return PreDownloadAction.ShowWebSheet(
                url = homepage.ifBlank { file.fileUrl },
                mode = WebSheetMode.AUTO_OPEN,
                params = params,
                showContinueButton = true,
            )
        }

        // All flags false
        return PreDownloadAction.DirectEnqueue(params)
    }

    // ── Helpers ────────────────────────────────────────────────────

    private fun buildSourceChooseUrl(fileUrl: String): String {
        val separator = if ('?' in fileUrl) "&" else "?"
        return "${fileUrl}${separator}src=choose&fetch=$FETCH_VERSION"
    }

    /**
     * Resolves a homepage URL for the pack. The `homepage` field is on
     * [me.zincbox.tscs.data.dto.PackDetailResponse] but not on [CatalogPackageDto], so for catalog-level
     * usage we fall back to empty string (caller should provide homepage
     * from the detail response when available).
     */
    private fun resolveHomepage(file: PackFileDto): String {
        // homepage is available on PackDetailResponse, not on catalog DTO.
        // For pre-download routing the caller supplies it via the file or
        // passes it separately. Fall back to file URL as last resort.
        return file.fileUrl
    }

    companion object {
        private const val FETCH_VERSION = "3.1.6"
    }
}

/** Thrown when external storage permission has not been granted. */
class StorageNotGrantedException : RuntimeException("External storage permission not granted")
