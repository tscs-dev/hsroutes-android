package me.zincbox.tscs.domain.model

import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.database.InstallMode

/**
 * Result of [me.zincbox.tscs.domain.usecase.ResolveDownloadActionUseCase]: either a pure
 * browse-only page, or a complete pre-download plan.
 */
sealed class PreDownloadAction {

    /**
     * `noFile == true`: open the homepage as a full-screen browse-only page. No version
     * confirmation or download stage applies.
     */
    data class BrowseOnly(val homepageUrl: String) : PreDownloadAction()

    /**
     * A download flow, optionally gated by a version-change confirmation. The caller must
     * show [DownloadPlan.confirmation] first (when non-null), then execute [DownloadPlan.steps]
     * in order. If [DownloadPlan.steps] is empty, or after every step has been continued,
     * the flow ends by enqueueing [DownloadPlan.params].
     */
    data class Download(val plan: DownloadPlan) : PreDownloadAction()
}

/**
 * Complete, side-effect-free description of a pre-download flow.
 */
data class DownloadPlan(
    val confirmation: VersionChangeConfirmation? = null,
    val steps: List<DownloadStep> = emptyList(),
    val params: EnqueueParams,
)

/**
 * Outer confirmation shown before any WebView step. After confirmation the flow continues
 * with the already-resolved [DownloadPlan] instead of enqueueing directly.
 */
data class VersionChangeConfirmation(
    val packId: String,
    val platform: GamePlatform,
    val installedVersion: Version,
    val targetVersion: String,
)

/** How a pre-download WebView step should be presented. */
enum class WebSheetPresentation {
    /** Expanded sheet using the entire available height. */
    FULL_SCREEN,

    /** Bottom sheet that opens at the partially-expanded (half-screen) anchor. */
    HALF_SCREEN,
}

/**
 * One ordered page in a [DownloadPlan].
 *
 * The subtype determines the interaction contract:
 * - [Notice] is the full-screen `autoOpen` step. It may only be continued (button or the
 *   `hsroutes:///ui/download/continue` link); ordinary download triggers are ignored.
 * - [GuidedDownload] is the full-screen guided page and is allowed to submit a download.
 * - [SourceChoose] is the half-screen source chooser and is allowed to submit a download.
 */
sealed interface DownloadStep {
    val url: String
    val presentation: WebSheetPresentation
    val acceptsContinueLink: Boolean
    val acceptsDownloadTriggers: Boolean

    data class Notice(
        override val url: String,
        val showContinueButton: Boolean,
    ) : DownloadStep {
        override val presentation: WebSheetPresentation = WebSheetPresentation.FULL_SCREEN
        override val acceptsContinueLink: Boolean = true
        override val acceptsDownloadTriggers: Boolean = false
    }

    data class GuidedDownload(override val url: String) : DownloadStep {
        override val presentation: WebSheetPresentation = WebSheetPresentation.FULL_SCREEN
        override val acceptsContinueLink: Boolean = false
        override val acceptsDownloadTriggers: Boolean = true
    }

    data class SourceChoose(override val url: String) : DownloadStep {
        override val presentation: WebSheetPresentation = WebSheetPresentation.HALF_SCREEN
        override val acceptsContinueLink: Boolean = false
        override val acceptsDownloadTriggers: Boolean = true
    }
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
