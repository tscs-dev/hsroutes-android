package me.zincbox.tscs.domain.usecase

import kotlinx.coroutines.flow.first
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.database.InstallMode
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.StoragePermissionHelper
import me.zincbox.tscs.data.dto.CatalogPackageDto
import me.zincbox.tscs.data.dto.PackFileDto
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.domain.model.DownloadPlan
import me.zincbox.tscs.domain.model.DownloadStep
import me.zincbox.tscs.domain.model.EnqueueParams
import me.zincbox.tscs.domain.model.PackPlatformKey
import me.zincbox.tscs.domain.model.PreDownloadAction
import me.zincbox.tscs.domain.model.VersionChangeConfirmation
import javax.inject.Inject

/**
 * Pre-download routing state machine (general-plan §7.1).
 *
 * A downloadable flow is an ordered plan:
 * 1. optional outer version-change confirmation;
 * 2. optional full-screen `autoOpen` notice;
 * 3. one final guided page, source-choice page, or direct enqueue.
 *
 * @throws StorageNotGrantedException if external storage permission is missing for a
 * download-capable flow. `noFile` is a browse-only flow and does not require storage access.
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
        if (file.noFile) {
            return PreDownloadAction.BrowseOnly(homepage.ifBlank { file.fileUrl })
        }

        if (!permissionHelper.hasPermission()) {
            throw StorageNotGrantedException()
        }

        val installedVersion = if (installMode == InstallMode.INSTALL) {
            inventoryManager.inventory.value.activeVersions[
                PackPlatformKey(pack.identifier, platform)
            ]?.version
        } else {
            null
        }
        val userChooseSource = prefs.chooseSource.first()

        return buildPreDownloadAction(
            pack = pack,
            file = file,
            platform = platform,
            installMode = installMode,
            autoOpen = autoOpen,
            homepage = homepage,
            installedVersion = installedVersion,
            throttleValue = catalogRepo.state.value.devSpec.throttleValue,
            userChooseSource = userChooseSource,
        )
    }
}

/**
 * Pure routing planner, kept side-effect free so the complete flag matrix can be tested
 * directly against the production implementation.
 */
internal fun buildPreDownloadAction(
    pack: CatalogPackageDto,
    file: PackFileDto,
    platform: GamePlatform,
    installMode: InstallMode,
    autoOpen: Boolean,
    homepage: String,
    installedVersion: Version?,
    throttleValue: Int,
    userChooseSource: Boolean,
): PreDownloadAction {
    if (file.noFile) {
        return PreDownloadAction.BrowseOnly(homepage.ifBlank { file.fileUrl })
    }

    val confirmation = if (installMode == InstallMode.INSTALL && installedVersion != null) {
        VersionChangeConfirmation(
            packId = pack.identifier,
            platform = platform,
            installedVersion = installedVersion,
            targetVersion = file.version,
        )
    } else {
        null
    }

    val params = EnqueueParams(
        packId = pack.identifier,
        platform = platform,
        authorEmail = pack.uploader,
        targetVersion = file.version,
        installMode = if (confirmation != null) InstallMode.CHANGE_VERSION else installMode,
        titleLo = pack.nameLo,
        titleEn = pack.nameEn,
        thumbnailUrl = pack.thumbnail,
        entryDownloadUrl = file.fileUrl,
        referer = file.referer,
        throttleValue = throttleValue,
    )

    val steps = buildList {
        if (autoOpen) {
            add(
                DownloadStep.Notice(
                    url = homepage.ifBlank { file.fileUrl },
                    showContinueButton = !file.forceView,
                )
            )
        }

        // guidedDownload takes priority over sourceChoose: the two pages are never offered
        // together. The user's chooseSource preference only governs the source-choice stage.
        when {
            file.guidedDownload -> add(
                DownloadStep.GuidedDownload(
                    url = file.fileUrl.ifBlank { homepage },
                )
            )
            file.sourceChoose && userChooseSource -> add(
                DownloadStep.SourceChoose(
                    url = buildSourceChooseUrl(file.fileUrl),
                )
            )
        }
    }

    return PreDownloadAction.Download(
        DownloadPlan(
            confirmation = confirmation,
            steps = steps,
            params = params,
        )
    )
}

internal fun buildSourceChooseUrl(fileUrl: String): String {
    val separator = if ('?' in fileUrl) "&" else "?"
    return "${fileUrl}${separator}src=choose&fetch=$FETCH_VERSION"
}

private const val FETCH_VERSION = "3.1.6"

/** Thrown when external storage permission has not been granted. */
class StorageNotGrantedException : RuntimeException("External storage permission not granted")
