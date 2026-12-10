package me.zincbox.tscs.domain.usecase

import kotlinx.coroutines.flow.first
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.StoragePermissionHelper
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
     * Resolves the download action for the given pack / platform / file combination.
     *
     * @param pack      The catalog package entry.
     * @param file      The specific file (version) to download.
     * @param platform  The target game platform.
     * @param isUpdate  `true` for one-click update to latest; `false` for manual version pick.
     */
    suspend fun resolve(
        pack: CatalogPackageDto,
        file: PackFileDto,
        platform: GamePlatform,
        isUpdate: Boolean,
    ): PreDownloadAction {
        // ── Step 1: Storage permission guard ─────────────────────────
        if (!permissionHelper.hasPermission()) {
            throw StorageNotGrantedException()
        }

        // ── Step 2: Version conflict check ───────────────────────────
        if (!isUpdate) {
            val key = PackPlatformKey(pack.identifier, platform)
            val active = inventoryManager.inventory.value.activeVersions[key]
            if (active != null) {
                return PreDownloadAction.BlockedNeedUninstall(
                    packId = pack.identifier,
                    platform = platform,
                    installedVersion = active.version,
                )
            }
        }

        // ── Step 3: Build EnqueueParams ──────────────────────────────
        val devSpec = catalogRepo.state.value.devSpec
        val params = EnqueueParams(
            packId = pack.identifier,
            platform = platform,
            authorEmail = pack.uploader,
            targetVersion = file.version,
            isUpdate = isUpdate,
            titleLo = pack.nameLo,
            titleEn = pack.nameEn,
            thumbnailUrl = pack.thumbnail,
            entryDownloadUrl = file.fileUrl,
            referer = file.referer,
            throttleValue = devSpec.throttleValue,
        )

        // ── Step 4: Flag-based routing (priority order per §7.1) ─────

        // 4a. noFile → browse only
        if (file.noFile) {
            val homepage = pack.resolveHomepage(file)
            return PreDownloadAction.BrowseOnly(homepage)
        }

        // 4b. sourceChoose (default true) — only if user hasn't disabled it
        val userChooseSource = prefs.chooseSource.first()
        if (file.sourceChoose && userChooseSource) {
            val sourceUrl = buildSourceChooseUrl(file.fileUrl)
            return PreDownloadAction.ShowWebSheet(
                url = sourceUrl,
                mode = WebSheetMode.SOURCE_CHOOSE,
                params = params,
                showContinueButton = false,
            )
        }

        // 4c. guidedDownload
        if (file.guidedDownload) {
            val url = file.fileUrl.ifBlank { pack.resolveHomepage(file) }
            return PreDownloadAction.ShowWebSheet(
                url = url,
                mode = WebSheetMode.GUIDED_DOWNLOAD,
                params = params,
                showContinueButton = false,
            )
        }

        // 4d. autoOpen + forceView
        if (file.forceView) {
            // forceView implies autoOpen per the flag hierarchy
            val url = pack.resolveHomepage(file).ifBlank { file.fileUrl }
            return PreDownloadAction.ShowWebSheet(
                url = url,
                mode = WebSheetMode.FORCE_VIEW,
                params = params,
                showContinueButton = false,
            )
        }

        // 4e. autoOpen only (without forceView)
        // Note: autoOpen is a package-level flag on PackDetailResponse;
        // when calling this use case from the detail page, check autoOpen
        // on the detail response and pass it through the file dto.
        // For catalog-level quick actions, autoOpen is not available,
        // so we check the file URL emptiness as a proxy.
        // The actual autoOpen flag handling is integrated at call site.

        // 4f. All flags false → direct enqueue
        return PreDownloadAction.DirectEnqueue(params)
    }

    /**
     * Variant that accepts an explicit `autoOpen` flag (from [PackDetailResponse]).
     * This is the full-featured version called from the detail page.
     */
    suspend fun resolveWithDetailFlags(
        pack: CatalogPackageDto,
        file: PackFileDto,
        platform: GamePlatform,
        isUpdate: Boolean,
        autoOpen: Boolean,
    ): PreDownloadAction {
        // Run base checks first (permission, version conflict)
        if (!permissionHelper.hasPermission()) {
            throw StorageNotGrantedException()
        }

        if (!isUpdate) {
            val key = PackPlatformKey(pack.identifier, platform)
            val active = inventoryManager.inventory.value.activeVersions[key]
            if (active != null) {
                return PreDownloadAction.BlockedNeedUninstall(
                    packId = pack.identifier,
                    platform = platform,
                    installedVersion = active.version,
                )
            }
        }

        val devSpec = catalogRepo.state.value.devSpec
        val params = EnqueueParams(
            packId = pack.identifier,
            platform = platform,
            authorEmail = pack.uploader,
            targetVersion = file.version,
            isUpdate = isUpdate,
            titleLo = pack.nameLo,
            titleEn = pack.nameEn,
            thumbnailUrl = pack.thumbnail,
            entryDownloadUrl = file.fileUrl,
            referer = file.referer,
            throttleValue = devSpec.throttleValue,
        )

        // noFile
        if (file.noFile) {
            return PreDownloadAction.BrowseOnly(pack.resolveHomepage(file))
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
                url = file.fileUrl.ifBlank { pack.resolveHomepage(file) },
                mode = WebSheetMode.GUIDED_DOWNLOAD,
                params = params,
                showContinueButton = false,
            )
        }

        // autoOpen + forceView
        if (autoOpen && file.forceView) {
            return PreDownloadAction.ShowWebSheet(
                url = pack.resolveHomepage(file).ifBlank { file.fileUrl },
                mode = WebSheetMode.FORCE_VIEW,
                params = params,
                showContinueButton = false,
            )
        }

        // autoOpen only
        if (autoOpen) {
            return PreDownloadAction.ShowWebSheet(
                url = pack.resolveHomepage(file).ifBlank { file.fileUrl },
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
     * [PackDetailResponse] but not on [CatalogPackageDto], so for catalog-level
     * usage we fall back to empty string (caller should provide homepage
     * from the detail response when available).
     */
    private fun CatalogPackageDto.resolveHomepage(file: PackFileDto): String {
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
