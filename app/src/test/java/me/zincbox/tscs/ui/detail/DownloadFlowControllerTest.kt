package me.zincbox.tscs.ui.detail

import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.database.InstallMode
import me.zincbox.tscs.domain.model.DownloadPlan
import me.zincbox.tscs.domain.model.DownloadStep
import me.zincbox.tscs.domain.model.EnqueueParams
import me.zincbox.tscs.domain.model.PreDownloadAction
import me.zincbox.tscs.domain.model.VersionChangeConfirmation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadFlowControllerTest {

    private fun params(version: String = "1.0.0") = EnqueueParams(
        packId = "line",
        platform = GamePlatform.HMMSIM,
        authorEmail = "author@example.com",
        targetVersion = version,
        installMode = InstallMode.INSTALL,
        titleLo = "线路",
        titleEn = "Line",
        thumbnailUrl = "https://example.com/thumb.jpg",
        entryDownloadUrl = "https://example.com/original.zip",
        referer = "https://example.com/referer",
        throttleValue = 7,
    )

    private fun plan(
        steps: List<DownloadStep> = emptyList(),
        confirmation: VersionChangeConfirmation? = null,
        params: EnqueueParams = params(),
    ) = DownloadPlan(confirmation = confirmation, steps = steps, params = params)

    @Test
    fun `direct plan commits immediately without leaving an overlay`() {
        val controller = DownloadFlowController()
        val params = params()

        val commit = controller.onResolved(PreDownloadAction.Download(plan(params = params)))

        assertTrue(commit is DownloadFlowCommit.Enqueue)
        assertSame(params, (commit as DownloadFlowCommit.Enqueue).params)
        assertNull(controller.overlay.value)
    }

    @Test
    fun `browse only plan never commits and shows the resolved page`() {
        val controller = DownloadFlowController()

        val commit = controller.onResolved(PreDownloadAction.BrowseOnly("https://example.com/home"))

        assertNull(commit)
        assertEquals(
            DownloadOverlayState.BrowseOnly("https://example.com/home"),
            controller.overlay.value,
        )
    }

    @Test
    fun `version confirmation is outer and only the current dialog can confirm it`() {
        val controller = DownloadFlowController()
        val notice = DownloadStep.Notice("https://example.com/home", showContinueButton = true)
        val confirmation = VersionChangeConfirmation(
            packId = "line",
            platform = GamePlatform.HMMSIM,
            installedVersion = Version("0.9.0"),
            targetVersion = "1.0.0",
        )

        assertNull(
            controller.onResolved(
                PreDownloadAction.Download(plan(steps = listOf(notice), confirmation = confirmation))
            )
        )
        val dialog = controller.overlay.value as DownloadOverlayState.VersionConfirm
        val equalButStale = dialog.copy()

        assertNull(controller.confirmVersionChange(equalButStale))
        assertSame(dialog, controller.overlay.value)

        assertNull(controller.confirmVersionChange(dialog))
        val firstStep = controller.overlay.value as DownloadOverlayState.WebStep
        assertEquals(0, firstStep.stepIndex)
        assertEquals(notice, firstStep.step)
    }

    @Test
    fun `confirming a direct plan enqueues it instead of enqueueing before confirmation`() {
        val controller = DownloadFlowController()
        val confirmation = VersionChangeConfirmation(
            packId = "line",
            platform = GamePlatform.HMMSIM,
            installedVersion = Version("0.9.0"),
            targetVersion = "1.0.0",
        )
        controller.onResolved(PreDownloadAction.Download(plan(confirmation = confirmation)))
        val dialog = controller.overlay.value as DownloadOverlayState.VersionConfirm

        val commit = controller.confirmVersionChange(dialog)

        assertTrue(commit is DownloadFlowCommit.Enqueue)
        assertNull(controller.overlay.value)
    }

    @Test
    fun `notice cannot download and advances only to its final source page`() {
        val controller = DownloadFlowController()
        val steps = listOf(
            DownloadStep.Notice("https://example.com/home", showContinueButton = false),
            DownloadStep.SourceChoose("https://example.com/original.zip?src=choose&fetch=3.1.6"),
        )
        controller.onResolved(PreDownloadAction.Download(plan(steps = steps)))
        val notice = controller.overlay.value as DownloadOverlayState.WebStep

        assertNull(
            controller.onWebDownloadIntercepted(
                notice, "https://example.com/file.zip", null, null, null,
            )
        )
        assertSame(notice, controller.overlay.value)

        val next = controller.continueNotice(notice)
        assertNull(next)
        val source = controller.overlay.value as DownloadOverlayState.WebStep
        assertEquals(1, source.stepIndex)
        assertNull(controller.continueNotice(source))
        assertSame(source, controller.overlay.value)
    }

    @Test
    fun `final page submits intercepted metadata and blank url falls back to the original`() {
        val controller = DownloadFlowController()
        val params = params(version = "2.0.0")
        val steps = listOf(
            DownloadStep.GuidedDownload("https://example.com/guide"),
        )
        controller.onResolved(PreDownloadAction.Download(plan(steps = steps, params = params)))
        val finalStep = controller.overlay.value as DownloadOverlayState.WebStep

        val commit = controller.onWebDownloadIntercepted(
            overlay = finalStep,
            interceptedUrl = "",
            cookie = "sid=1",
            referer = "https://example.com/guide",
            userAgent = "TestUA",
        )

        assertTrue(commit is DownloadFlowCommit.EnqueueIntercepted)
        commit as DownloadFlowCommit.EnqueueIntercepted
        assertSame(params, commit.params)
        assertEquals("https://example.com/original.zip", commit.interceptedUrl)
        assertEquals("sid=1", commit.cookie)
        assertEquals("https://example.com/guide", commit.referer)
        assertEquals("TestUA", commit.userAgent)
        assertNull(controller.overlay.value)
    }

    @Test
    fun `notice as the last step enqueues on continue`() {
        val controller = DownloadFlowController()
        val steps = listOf(
            DownloadStep.Notice("https://example.com/home", showContinueButton = true),
        )
        controller.onResolved(PreDownloadAction.Download(plan(steps = steps)))
        val notice = controller.overlay.value as DownloadOverlayState.WebStep

        val commit = controller.continueNotice(notice)

        assertTrue(commit is DownloadFlowCommit.Enqueue)
        assertNull(controller.overlay.value)
    }

    @Test
    fun `dismiss invalidates the flow before stale callbacks from the same page arrive`() {
        val controller = DownloadFlowController()
        val originalParams = params()
        val steps = listOf(DownloadStep.SourceChoose("https://example.com/original.zip?src=choose"))
        controller.onResolved(PreDownloadAction.Download(plan(steps = steps, params = originalParams)))
        val oldStep = controller.overlay.value as DownloadOverlayState.WebStep

        controller.dismiss(oldStep)

        assertNull(
            controller.onWebDownloadIntercepted(
                oldStep, "https://example.com/late.zip", "late-cookie", null, null,
            )
        )
        assertNull(controller.overlay.value)
    }

    @Test
    fun `a stale dismiss or stage callback cannot affect a newer flow`() {
        val controller = DownloadFlowController()
        val steps = listOf(
            DownloadStep.Notice("https://example.com/home", showContinueButton = true),
            DownloadStep.SourceChoose("https://example.com/original.zip?src=choose"),
        )
        controller.onResolved(PreDownloadAction.Download(plan(steps = steps)))
        val oldNotice = controller.overlay.value as DownloadOverlayState.WebStep
        controller.continueNotice(oldNotice)
        val oldSource = controller.overlay.value as DownloadOverlayState.WebStep

        // A late onDismissRequest from the old full-screen notice after source has appeared.
        controller.dismiss(oldNotice)
        assertSame(oldSource, controller.overlay.value)

        controller.dismiss(oldSource)
        controller.onResolved(PreDownloadAction.Download(plan(steps = steps)))
        val newNotice = controller.overlay.value as DownloadOverlayState.WebStep
        controller.continueNotice(newNotice)
        val newSource = controller.overlay.value as DownloadOverlayState.WebStep

        assertNull(
            controller.onWebDownloadIntercepted(
                oldSource, "https://example.com/stale.zip", null, null, null,
            )
        )
        controller.dismiss(oldSource)
        controller.dismiss(oldNotice)
        assertSame(newSource, controller.overlay.value)
    }
}
