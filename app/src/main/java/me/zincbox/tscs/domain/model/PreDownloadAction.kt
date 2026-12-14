package me.zincbox.tscs.domain.model

import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.database.InstallMode

/**
 * Result of [me.zincbox.tscs.domain.usecase.ResolveDownloadActionUseCase]: determines what happens when the
 * user taps a download / update button for a specific (pack, platform, file).
 */
sealed class PreDownloadAction {

    /** All flags are default — enqueue the download task immediately. */
    data class DirectEnqueue(val params: EnqueueParams) : PreDownloadAction()

    /**
     * A WebView bottom-sheet must be shown first (source selection, guided
     * download, autoOpen preview, or forceView page).
     */
    data class ShowWebSheet(
        val url: String,
        val mode: WebSheetMode,
        val params: EnqueueParams,
        val showContinueButton: Boolean,
    ) : PreDownloadAction()

    /** `noFile == true` — the pack has no downloadable file; open the homepage. */
    data class BrowseOnly(val homepageUrl: String) : PreDownloadAction()

    /**
     * A different version is already installed. The user must confirm the
     * version change before the download proceeds.
     */
    data class ConfirmVersionChange(
        val packId: String,
        val platform: GamePlatform,
        val installedVersion: Version,
        val targetVersion: String,
        val params: EnqueueParams,
    ) : PreDownloadAction()
}

/** Determines the WebView behaviour inside [me.zincbox.tscs.ui.detail.PreDownloadWebSheet]. */
enum class WebSheetMode {
    /** `sourceChoose == true`: fileUrl with `?src=choose&fetch=3.1.6`; any download trigger enqueues. */
    SOURCE_CHOOSE,
    /** `guidedDownload == true`: page-guided `.zip` download or `bcs://` protocol trigger. */
    GUIDED_DOWNLOAD,
    /** `autoOpen == true` only: homepage preview with a "Continue Download" footer button. */
    AUTO_OPEN,
    /** `autoOpen == true && forceView == true`: forced preview; download only via page trigger. */
    FORCE_VIEW,
}

/**
 * All parameters needed to create a [me.zincbox.tscs.core.database.DownloadTaskEntity] and schedule
 * a background download job.
 */
data class EnqueueParams(
    val packId: String,
    val platform: GamePlatform,
    val authorEmail: String,
    val targetVersion: String,
    val installMode: InstallMode,
    val titleLo: String,
    val titleEn: String,
    val thumbnailUrl: String,
    val entryDownloadUrl: String,
    val referer: String,
    val throttleValue: Int,
)
