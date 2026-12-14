package me.zincbox.tscs.domain.usecase

import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.database.InstallMode
import me.zincbox.tscs.core.storage.ParsedLocalFile
import me.zincbox.tscs.data.dto.CatalogPackageDto
import me.zincbox.tscs.data.dto.PackFileDto
import me.zincbox.tscs.data.repository.DevSpec
import me.zincbox.tscs.domain.model.EnqueueParams
import me.zincbox.tscs.domain.model.LocalInventory
import me.zincbox.tscs.domain.model.PackPlatformKey
import me.zincbox.tscs.domain.model.PreDownloadAction
import me.zincbox.tscs.domain.model.WebSheetMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Tests the download pre-routing logic from general-plan §7.1.
 *
 * Since the actual [ResolveDownloadActionUseCase] depends on Android-only
 * classes (StoragePermissionHelper, Hilt-injected singletons), this test
 * validates the pure routing algorithm extracted inline. The logic exactly
 * mirrors the use case implementation.
 */
class ResolveDownloadActionUseCaseTest {

    // ── Mutable test state ────────────────────────────────────────

    private var hasStoragePermission = true
    private var userChooseSource = true
    private var inventory = LocalInventory.EMPTY
    private var devSpec = DevSpec()

    // ── Test fixtures ─────────────────────────────────────────────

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

    @Before
    fun setUp() {
        hasStoragePermission = true
        userChooseSource = true
        inventory = LocalInventory.EMPTY
        devSpec = DevSpec()
    }

    // ── Inline routing logic (mirrors ResolveDownloadActionUseCase) ──

    private fun resolveAction(
        pack: CatalogPackageDto,
        file: PackFileDto,
        platform: GamePlatform,
        installMode: InstallMode = InstallMode.INSTALL,
        autoOpen: Boolean = false,
    ): PreDownloadAction {
        if (!hasStoragePermission) throw StorageNotGrantedException()

        if (installMode == InstallMode.INSTALL) {
            val key = PackPlatformKey(pack.identifier, platform)
            val active = inventory.activeVersions[key]
            if (active != null) {
                val changeParams = EnqueueParams(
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
                )
                return PreDownloadAction.ConfirmVersionChange(
                    packId = pack.identifier,
                    platform = platform,
                    installedVersion = active.version,
                    targetVersion = file.version,
                    params = changeParams,
                )
            }
        }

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

        if (file.noFile) return PreDownloadAction.BrowseOnly(file.fileUrl)

        if (file.sourceChoose && userChooseSource) {
            val sep = if ('?' in file.fileUrl) "&" else "?"
            return PreDownloadAction.ShowWebSheet(
                url = "${file.fileUrl}${sep}src=choose&fetch=3.1.6",
                mode = WebSheetMode.SOURCE_CHOOSE,
                params = params,
                showContinueButton = false,
            )
        }

        if (file.guidedDownload) {
            return PreDownloadAction.ShowWebSheet(
                url = file.fileUrl,
                mode = WebSheetMode.GUIDED_DOWNLOAD,
                params = params,
                showContinueButton = false,
            )
        }

        if (autoOpen && file.forceView) {
            return PreDownloadAction.ShowWebSheet(
                url = file.fileUrl,
                mode = WebSheetMode.FORCE_VIEW,
                params = params,
                showContinueButton = false,
            )
        }

        if (autoOpen) {
            return PreDownloadAction.ShowWebSheet(
                url = file.fileUrl,
                mode = WebSheetMode.AUTO_OPEN,
                params = params,
                showContinueButton = true,
            )
        }

        return PreDownloadAction.DirectEnqueue(params)
    }

    // ── Permission guard ──────────────────────────────────────────

    @Test(expected = StorageNotGrantedException::class)
    fun `throws when storage permission not granted`() {
        hasStoragePermission = false
        resolveAction(testPack, testFile, GamePlatform.HMMSIM)
    }

    // ── Version conflict ──────────────────────────────────────────

    @Test
    fun `prompts version change when same packId already installed`() {
        val existingFile = ParsedLocalFile.ManagedBcs(
            file = File("/Hmmsim/test.zip"),
            platform = GamePlatform.HMMSIM,
            packId = "test_line",
            version = Version("0.9.0"),
            sizeBytes = 1000,
            lastModifiedMillis = System.currentTimeMillis(),
        )
        inventory = LocalInventory(
            allFiles = listOf(existingFile),
            bcsGrouped = mapOf(PackPlatformKey("test_line", GamePlatform.HMMSIM) to listOf(existingFile)),
            activeVersions = mapOf(PackPlatformKey("test_line", GamePlatform.HMMSIM) to existingFile),
            switchedRoutes = emptyList(),
            unmanagedFiles = emptyList(),
        )

        val result = resolveAction(testPack, testFile, GamePlatform.HMMSIM)
        assertTrue(result is PreDownloadAction.ConfirmVersionChange)
        val confirm = result as PreDownloadAction.ConfirmVersionChange
        assertEquals("test_line", confirm.packId)
        assertEquals(GamePlatform.HMMSIM, confirm.platform)
        assertEquals(Version("0.9.0"), confirm.installedVersion)
        assertEquals("1.0.0", confirm.targetVersion)
        assertEquals(InstallMode.CHANGE_VERSION, confirm.params.installMode)
    }

    @Test
    fun `allows update even when already installed`() {
        val existingFile = ParsedLocalFile.ManagedBcs(
            file = File("/Hmmsim/test.zip"),
            platform = GamePlatform.HMMSIM,
            packId = "test_line",
            version = Version("0.9.0"),
            sizeBytes = 1000,
            lastModifiedMillis = System.currentTimeMillis(),
        )
        inventory = LocalInventory(
            allFiles = listOf(existingFile),
            bcsGrouped = mapOf(PackPlatformKey("test_line", GamePlatform.HMMSIM) to listOf(existingFile)),
            activeVersions = mapOf(PackPlatformKey("test_line", GamePlatform.HMMSIM) to existingFile),
            switchedRoutes = emptyList(),
            unmanagedFiles = emptyList(),
        )

        val result = resolveAction(testPack, testFile, GamePlatform.HMMSIM, installMode = InstallMode.UPDATE)
        assertFalse(result is PreDownloadAction.ConfirmVersionChange)
    }

    @Test
    fun `different platform does not conflict`() {
        val existingFile = ParsedLocalFile.ManagedBcs(
            file = File("/Hmmsim/test.zip"),
            platform = GamePlatform.HMMSIM,
            packId = "test_line",
            version = Version("0.9.0"),
            sizeBytes = 1000,
            lastModifiedMillis = System.currentTimeMillis(),
        )
        inventory = LocalInventory(
            allFiles = listOf(existingFile),
            bcsGrouped = mapOf(PackPlatformKey("test_line", GamePlatform.HMMSIM) to listOf(existingFile)),
            activeVersions = mapOf(PackPlatformKey("test_line", GamePlatform.HMMSIM) to existingFile),
            switchedRoutes = emptyList(),
            unmanagedFiles = emptyList(),
        )

        val file = testFile.copy(platform = "hmmsimlegacy", sourceChoose = false)
        val result = resolveAction(testPack, file, GamePlatform.HMMSIM_LEGACY)
        assertTrue("Different platform should not block", result is PreDownloadAction.DirectEnqueue)
    }

    // ── Flag-based routing ────────────────────────────────────────

    @Test
    fun `all flags false produces DirectEnqueue`() {
        val file = testFile.copy(sourceChoose = false)
        val result = resolveAction(testPack, file, GamePlatform.HMMSIM)
        assertTrue(result is PreDownloadAction.DirectEnqueue)
        val enqueue = result as PreDownloadAction.DirectEnqueue
        assertEquals("test_line", enqueue.params.packId)
        assertEquals(GamePlatform.HMMSIM, enqueue.params.platform)
        assertEquals("1.0.0", enqueue.params.targetVersion)
        assertEquals("author@test.com", enqueue.params.authorEmail)
    }

    @Test
    fun `noFile produces BrowseOnly`() {
        val file = testFile.copy(noFile = true)
        val result = resolveAction(testPack, file, GamePlatform.HMMSIM)
        assertTrue(result is PreDownloadAction.BrowseOnly)
    }

    @Test
    fun `sourceChoose with user pref on produces SOURCE_CHOOSE`() {
        userChooseSource = true
        val result = resolveAction(testPack, testFile, GamePlatform.HMMSIM)
        assertTrue(result is PreDownloadAction.ShowWebSheet)
        val sheet = result as PreDownloadAction.ShowWebSheet
        assertEquals(WebSheetMode.SOURCE_CHOOSE, sheet.mode)
        assertTrue(sheet.url.contains("src=choose"))
        assertTrue(sheet.url.contains("fetch=3.1.6"))
        assertFalse(sheet.showContinueButton)
    }

    @Test
    fun `sourceChoose with user pref off falls through`() {
        userChooseSource = false
        val result = resolveAction(testPack, testFile, GamePlatform.HMMSIM)
        assertTrue(result is PreDownloadAction.DirectEnqueue)
    }

    @Test
    fun `guidedDownload produces GUIDED_DOWNLOAD`() {
        val file = testFile.copy(sourceChoose = false, guidedDownload = true)
        val result = resolveAction(testPack, file, GamePlatform.HMMSIM)
        assertTrue(result is PreDownloadAction.ShowWebSheet)
        assertEquals(WebSheetMode.GUIDED_DOWNLOAD, (result as PreDownloadAction.ShowWebSheet).mode)
        assertFalse(result.showContinueButton)
    }

    @Test
    fun `autoOpen plus forceView produces FORCE_VIEW`() {
        val file = testFile.copy(sourceChoose = false, forceView = true)
        val result = resolveAction(testPack, file, GamePlatform.HMMSIM, autoOpen = true)
        assertTrue(result is PreDownloadAction.ShowWebSheet)
        assertEquals(WebSheetMode.FORCE_VIEW, (result as PreDownloadAction.ShowWebSheet).mode)
        assertFalse(result.showContinueButton)
    }

    @Test
    fun `autoOpen only produces AUTO_OPEN with continue button`() {
        val file = testFile.copy(sourceChoose = false)
        val result = resolveAction(testPack, file, GamePlatform.HMMSIM, autoOpen = true)
        assertTrue(result is PreDownloadAction.ShowWebSheet)
        val sheet = result as PreDownloadAction.ShowWebSheet
        assertEquals(WebSheetMode.AUTO_OPEN, sheet.mode)
        assertTrue(sheet.showContinueButton)
    }

    // ── DevSpec throttle propagation ──────────────────────────────

    @Test
    fun `throttleValue propagated to EnqueueParams`() {
        devSpec = DevSpec(throttleValue = 42)
        val file = testFile.copy(sourceChoose = false)
        val result = resolveAction(testPack, file, GamePlatform.HMMSIM)
        assertTrue(result is PreDownloadAction.DirectEnqueue)
        assertEquals(42, (result as PreDownloadAction.DirectEnqueue).params.throttleValue)
    }

    @Test
    fun `negative throttleValue propagated for ban simulation`() {
        devSpec = DevSpec(throttleValue = -1)
        val file = testFile.copy(sourceChoose = false)
        val result = resolveAction(testPack, file, GamePlatform.HMMSIM)
        assertTrue(result is PreDownloadAction.DirectEnqueue)
        assertEquals(-1, (result as PreDownloadAction.DirectEnqueue).params.throttleValue)
    }

    // ── Priority ordering ─────────────────────────────────────────

    @Test
    fun `noFile takes priority over sourceChoose`() {
        val file = testFile.copy(noFile = true, sourceChoose = true)
        val result = resolveAction(testPack, file, GamePlatform.HMMSIM)
        assertTrue(result is PreDownloadAction.BrowseOnly)
    }

    @Test
    fun `sourceChoose takes priority over guidedDownload`() {
        userChooseSource = true
        val file = testFile.copy(sourceChoose = true, guidedDownload = true)
        val result = resolveAction(testPack, file, GamePlatform.HMMSIM)
        assertTrue(result is PreDownloadAction.ShowWebSheet)
        assertEquals(WebSheetMode.SOURCE_CHOOSE, (result as PreDownloadAction.ShowWebSheet).mode)
    }

    @Test
    fun `guidedDownload takes priority over autoOpen`() {
        val file = testFile.copy(sourceChoose = false, guidedDownload = true)
        val result = resolveAction(testPack, file, GamePlatform.HMMSIM, autoOpen = true)
        assertTrue(result is PreDownloadAction.ShowWebSheet)
        assertEquals(WebSheetMode.GUIDED_DOWNLOAD, (result as PreDownloadAction.ShowWebSheet).mode)
    }

    // ── URL separator ─────────────────────────────────────────────

    @Test
    fun `sourceChoose uses question mark separator for plain URL`() {
        userChooseSource = true
        val result = resolveAction(testPack, testFile, GamePlatform.HMMSIM)
        val url = (result as PreDownloadAction.ShowWebSheet).url
        assertTrue(url.contains("?src=choose"))
    }

    @Test
    fun `sourceChoose uses ampersand separator when URL already has query`() {
        userChooseSource = true
        val file = testFile.copy(fileUrl = "https://example.com/dl?id=123")
        val result = resolveAction(testPack, file, GamePlatform.HMMSIM)
        val url = (result as PreDownloadAction.ShowWebSheet).url
        assertTrue(url.contains("&src=choose"))
    }

    // ── HL platform scenario ──────────────────────────────────────

    @Test
    fun `HL platform produces correct platform in params`() {
        val file = PackFileDto(
            platform = "hmmsimlegacy", version = "2.0.1", size = "140 MB",
            fileUrl = "https://example.com/hl.zip", sourceChoose = false,
        )
        val result = resolveAction(testPack, file, GamePlatform.HMMSIM_LEGACY)
        assertTrue(result is PreDownloadAction.DirectEnqueue)
        assertEquals(GamePlatform.HMMSIM_LEGACY, (result as PreDownloadAction.DirectEnqueue).params.platform)
    }
}
