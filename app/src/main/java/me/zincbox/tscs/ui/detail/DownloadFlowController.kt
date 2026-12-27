package me.zincbox.tscs.ui.detail

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.zincbox.tscs.domain.model.DownloadPlan
import me.zincbox.tscs.domain.model.DownloadStep
import me.zincbox.tscs.domain.model.EnqueueParams
import me.zincbox.tscs.domain.model.PreDownloadAction
import me.zincbox.tscs.domain.model.VersionChangeConfirmation

/** Single transient overlay owned by the detail page's download-flow state machine. */
sealed interface DownloadOverlayState {
    data class VersionConfirm(
        val confirmation: VersionChangeConfirmation,
        val plan: DownloadPlan,
    ) : DownloadOverlayState

    data class WebStep(
        val plan: DownloadPlan,
        val stepIndex: Int,
    ) : DownloadOverlayState {
        val step: DownloadStep get() = plan.steps[stepIndex]
    }

    data class BrowseOnly(val url: String) : DownloadOverlayState
}

/** Side effect produced when the flow reaches a terminal enqueue point. */
sealed interface DownloadFlowCommit {
    data class Enqueue(val params: EnqueueParams) : DownloadFlowCommit

    data class EnqueueIntercepted(
        val params: EnqueueParams,
        val interceptedUrl: String,
        val cookie: String?,
        val referer: String?,
        val userAgent: String?,
    ) : DownloadFlowCommit
}

/**
 * Pure state machine for the detail page's pre-download overlays.
 *
 * Every callback that can mutate state or enqueue is bound to the overlay instance that was
 * visible when the callback was created. A dismissed, replaced, or superseded step therefore
 * cannot act on a newer plan, including during the bottom sheet's hide animation.
 */
internal class DownloadFlowController {
    private val _overlay = MutableStateFlow<DownloadOverlayState?>(null)
    val overlay: StateFlow<DownloadOverlayState?> = _overlay.asStateFlow()

    /** Applies a freshly resolved plan. Returns a commit only when no overlay is needed. */
    fun onResolved(action: PreDownloadAction): DownloadFlowCommit? = when (action) {
        is PreDownloadAction.BrowseOnly -> {
            _overlay.value = DownloadOverlayState.BrowseOnly(action.homepageUrl)
            null
        }

        is PreDownloadAction.Download -> {
            val plan = action.plan
            val confirmation = plan.confirmation
            if (confirmation != null) {
                _overlay.value = DownloadOverlayState.VersionConfirm(
                    confirmation = confirmation,
                    plan = plan,
                )
                null
            } else {
                beginPlan(plan)
            }
        }
    }

    fun confirmVersionChange(overlay: DownloadOverlayState.VersionConfirm): DownloadFlowCommit? {
        if (_overlay.value !== overlay) return null
        return beginPlan(overlay.plan)
    }

    fun dismissVersionChangeConfirm(overlay: DownloadOverlayState.VersionConfirm) {
        if (_overlay.value === overlay) {
            _overlay.value = null
        }
    }

    /**
     * Continue the current notice, whether from its "Continue Download" button or the
     * `hsroutes:///ui/download/continue` link. Final guided/source pages cannot advance here.
     */
    fun continueNotice(overlay: DownloadOverlayState.WebStep): DownloadFlowCommit? {
        if (_overlay.value !== overlay) return null
        if (overlay.step !is DownloadStep.Notice) return null

        val nextIndex = overlay.stepIndex + 1
        return if (nextIndex >= overlay.plan.steps.size) {
            _overlay.value = null
            DownloadFlowCommit.Enqueue(overlay.plan.params)
        } else {
            _overlay.value = overlay.copy(stepIndex = nextIndex)
            null
        }
    }

    /**
     * Called only by the final guided/source-choice page. Notice and browse pages never
     * produce this callback, and a stale callback is rejected by the overlay identity check.
     */
    fun onWebDownloadIntercepted(
        overlay: DownloadOverlayState.WebStep,
        interceptedUrl: String,
        cookie: String?,
        referer: String?,
        userAgent: String?,
    ): DownloadFlowCommit.EnqueueIntercepted? {
        if (_overlay.value !== overlay) return null
        if (!overlay.step.acceptsDownloadTriggers) return null

        val params = overlay.plan.params
        _overlay.value = null
        return DownloadFlowCommit.EnqueueIntercepted(
            params = params,
            interceptedUrl = interceptedUrl.ifBlank { params.entryDownloadUrl },
            cookie = cookie,
            referer = referer,
            userAgent = userAgent,
        )
    }

    /** Invalidates the flow by identity; stale dismiss callbacks leave a newer overlay alone. */
    fun dismiss(overlay: DownloadOverlayState) {
        if (_overlay.value === overlay) {
            _overlay.value = null
        }
    }

    private fun beginPlan(plan: DownloadPlan): DownloadFlowCommit? {
        return if (plan.steps.isEmpty()) {
            _overlay.value = null
            DownloadFlowCommit.Enqueue(plan.params)
        } else {
            _overlay.value = DownloadOverlayState.WebStep(plan = plan, stepIndex = 0)
            null
        }
    }
}
