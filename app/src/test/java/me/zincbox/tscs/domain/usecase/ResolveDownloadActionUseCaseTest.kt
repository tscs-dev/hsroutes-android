package me.zincbox.tscs.domain.usecase

import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.database.InstallMode
import me.zincbox.tscs.data.dto.CatalogPackageDto
import me.zincbox.tscs.data.dto.PackFileDto
import me.zincbox.tscs.domain.model.DownloadPlan
import me.zincbox.tscs.domain.model.DownloadStep
import me.zincbox.tscs.domain.model.PreDownloadAction
import me.zincbox.tscs.domain.model.WebSheetPresentation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Exercises the production routing planner directly. The download matrix is intentionally
 * defined in terms of the ordered plan rather than individual UI modes.
 */
class ResolveDownloadActionUseCaseTest {

    private val testPack = CatalogPackageDto(
        identifier = "test_line",
        uploader = "author@test.com",
        nameLo = "测试线路",
        nameEn = "Test Line",
        thumbnail = "https://example.com/thumb.jpg",
        timestamp = 1700000000,
    )

    private val testFile = PackFileDto(
        platform = "hmmsim",
        version = "1.0.0",
        size = "100 MB",
        fileUrl = "https://example.com/download/test.zip",
    )

    private fun resolve(
        file: PackFileDto = testFile,
        platform: GamePlatform = GamePlatform.HMMSIM,
        installMode: InstallMode = InstallMode.INSTALL,
        autoOpen: Boolean = false,
        homepage: String = "https://example.com/home",
        installedVersion: Version? = null,
        throttleValue: Int = 0,
        userChooseSource: Boolean = true,
    ): PreDownloadAction = buildPreDownloadAction(
        pack = testPack,
        file = file,
        platform = platform,
        installMode = installMode,
        autoOpen = autoOpen,
        homepage = homepage,
        installedVersion = installedVersion,
        throttleValue = throttleValue,
        userChooseSource = userChooseSource,
    )

    private fun PreDownloadAction.downloadPlan(): DownloadPlan =
        (this as PreDownloadAction.Download).plan

    @Test
    fun `noFile is browse only and overrides every download stage and version confirmation`() {
        val file = testFile.copy(
            noFile = true,
            sourceChoose = true,
            guidedDownload = true,
            forceView = true,
        )

        val result = resolve(
            file = file,
            autoOpen = true,
            homepage = "",
            installedVersion = Version("0.9.0"),
        )

        assertTrue(result is PreDownloadAction.BrowseOnly)
        assertEquals(
            "https://example.com/download/test.zip",
            (result as PreDownloadAction.BrowseOnly).homepageUrl,
        )
    }

    @Test
    fun `noFile prefers the homepage when available`() {
        val result = resolve(file = testFile.copy(noFile = true), homepage = "https://example.com/notice")

        assertEquals(
            "https://example.com/notice",
            (result as PreDownloadAction.BrowseOnly).homepageUrl,
        )
    }

    @Test
    fun `all false flags enqueue directly with the original params`() {
        val result = resolve(file = testFile.copy(sourceChoose = false))

        val plan = result.downloadPlan()
        assertNull(plan.confirmation)
        assertTrue(plan.steps.isEmpty())
        assertEquals("test_line", plan.params.packId)
        assertEquals(GamePlatform.HMMSIM, plan.params.platform)
        assertEquals("1.0.0", plan.params.targetVersion)
        assertEquals("author@test.com", plan.params.authorEmail)
        assertEquals(InstallMode.INSTALL, plan.params.installMode)
    }

    @Test
    fun `installed version adds an outer confirmation but keeps the resolved flow`() {
        val result = resolve(
            file = testFile.copy(sourceChoose = true),
            autoOpen = true,
            installedVersion = Version("0.9.0"),
        )

        val plan = result.downloadPlan()
        val confirmation = plan.confirmation
        assertTrue(confirmation != null)
        assertEquals("test_line", confirmation!!.packId)
        assertEquals(GamePlatform.HMMSIM, confirmation.platform)
        assertEquals(Version("0.9.0"), confirmation.installedVersion)
        assertEquals("1.0.0", confirmation.targetVersion)
        assertEquals(InstallMode.CHANGE_VERSION, plan.params.installMode)
        assertEquals(2, plan.steps.size)
        assertTrue(plan.steps[0] is DownloadStep.Notice)
        assertTrue(plan.steps[1] is DownloadStep.SourceChoose)
    }

    @Test
    fun `update mode never adds a version confirmation`() {
        val result = resolve(
            file = testFile.copy(sourceChoose = false),
            installMode = InstallMode.UPDATE,
            installedVersion = Version("0.9.0"),
        )

        val plan = result.downloadPlan()
        assertNull(plan.confirmation)
        assertEquals(InstallMode.UPDATE, plan.params.installMode)
    }

    @Test
    fun `sourceChoose with preference on is a half screen page that accepts downloads`() {
        val step = resolve().downloadPlan().steps.single()

        assertTrue(step is DownloadStep.SourceChoose)
        assertTrue(step.url.contains("src=choose"))
        assertTrue(step.url.contains("fetch=3.1.6"))
        assertEquals(WebSheetPresentation.HALF_SCREEN, step.presentation)
        assertTrue(step.acceptsDownloadTriggers)
        assertFalse(step.acceptsContinueLink)
    }

    @Test
    fun `sourceChoose with preference off falls through to direct enqueue`() {
        val plan = resolve(userChooseSource = false).downloadPlan()

        assertTrue(plan.steps.isEmpty())
    }

    @Test
    fun `guided is full screen and takes priority over sourceChoose`() {
        val file = testFile.copy(sourceChoose = true, guidedDownload = true)
        val step = resolve(file = file, userChooseSource = true).downloadPlan().steps.single()

        assertTrue(step is DownloadStep.GuidedDownload)
        assertEquals(WebSheetPresentation.FULL_SCREEN, step.presentation)
        assertTrue(step.acceptsDownloadTriggers)
        assertFalse(step.acceptsContinueLink)
    }

    @Test
    fun `guided falls back to homepage when fileUrl is blank`() {
        val file = testFile.copy(sourceChoose = false, guidedDownload = true, fileUrl = "")

        val step = resolve(file = file, homepage = "https://example.com/home").downloadPlan().steps.single()

        assertEquals("https://example.com/home", step.url)
    }

    @Test
    fun `autoOpen prepends a full screen notice before sourceChoose`() {
        val steps = resolve(autoOpen = true).downloadPlan().steps

        assertEquals(2, steps.size)
        val notice = steps[0] as DownloadStep.Notice
        assertEquals("https://example.com/home", notice.url)
        assertEquals(WebSheetPresentation.FULL_SCREEN, notice.presentation)
        assertTrue(notice.showContinueButton)
        assertTrue(notice.acceptsContinueLink)
        assertFalse(notice.acceptsDownloadTriggers)
        assertTrue(steps[1] is DownloadStep.SourceChoose)
    }

    @Test
    fun `forceView only hides the continue button and keeps the notice confirmation semantics`() {
        val file = testFile.copy(sourceChoose = false, forceView = true)

        val steps = resolve(file = file, autoOpen = true).downloadPlan().steps

        val notice = steps.single() as DownloadStep.Notice
        assertFalse(notice.showContinueButton)
        assertTrue(notice.acceptsContinueLink)
        assertFalse(notice.acceptsDownloadTriggers)
    }

    @Test
    fun `forceView without autoOpen has no effect`() {
        val file = testFile.copy(sourceChoose = false, forceView = true)

        val plan = resolve(file = file, autoOpen = false).downloadPlan()

        assertTrue(plan.steps.isEmpty())
    }

    @Test
    fun `autoOpen comes before guided and does not add a source choice`() {
        val file = testFile.copy(sourceChoose = true, guidedDownload = true, forceView = true)

        val steps = resolve(file = file, autoOpen = true).downloadPlan().steps

        assertEquals(2, steps.size)
        assertTrue(steps[0] is DownloadStep.Notice)
        assertFalse((steps[0] as DownloadStep.Notice).showContinueButton)
        assertTrue(steps[1] is DownloadStep.GuidedDownload)
    }

    @Test
    fun `autoOpen with preference off and no guided stage only shows the notice`() {
        val steps = resolve(autoOpen = true, userChooseSource = false).downloadPlan().steps

        assertEquals(1, steps.size)
        assertTrue(steps.single() is DownloadStep.Notice)
    }

    @Test
    fun `autoOpen notice falls back to fileUrl when homepage is blank`() {
        val notice = resolve(autoOpen = true, homepage = "").downloadPlan().steps.first() as DownloadStep.Notice

        assertEquals("https://example.com/download/test.zip", notice.url)
    }

    @Test
    fun `sourceChoose adds the correct query separator`() {
        val plain = testFile.copy(fileUrl = "https://example.com/download/test.zip")
        val withQuery = testFile.copy(fileUrl = "https://example.com/dl?id=123")

        assertTrue(resolve(file = plain).downloadPlan().steps.single().url.contains("?src=choose"))
        assertTrue(resolve(file = withQuery).downloadPlan().steps.single().url.contains("&src=choose"))
    }

    @Test
    fun `throttle and platform are propagated to enqueue params`() {
        val file = PackFileDto(
            platform = "hmmsimlegacy",
            version = "2.0.1",
            size = "140 MB",
            fileUrl = "https://example.com/hl.zip",
            sourceChoose = false,
        )

        val plan = resolve(
            file = file,
            platform = GamePlatform.HMMSIM_LEGACY,
            throttleValue = -1,
            installMode = InstallMode.UPDATE,
        ).downloadPlan()

        assertEquals(-1, plan.params.throttleValue)
        assertEquals(GamePlatform.HMMSIM_LEGACY, plan.params.platform)
        assertEquals(InstallMode.UPDATE, plan.params.installMode)
    }
}
