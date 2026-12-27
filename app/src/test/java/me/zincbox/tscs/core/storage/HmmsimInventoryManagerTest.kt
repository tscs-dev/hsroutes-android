package me.zincbox.tscs.core.storage

import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.domain.model.LocalInventory
import me.zincbox.tscs.domain.model.PackPlatformKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class HmmsimInventoryManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // ── scanDirectory ──────────────────────────────────────────────────

    @Test
    fun `empty directory returns empty list`() {
        val dir = tempFolder.newFolder("empty")
        val result = HmmsimInventoryManager.scanDirectory(dir, GamePlatform.HMMSIM)!!
        assertTrue(result.isEmpty())
    }

    @Test
    fun `non-existent directory returns null`() {
        val dir = File(tempFolder.root, "nonexistent")
        val result = HmmsimInventoryManager.scanDirectory(dir, GamePlatform.HMMSIM)
        assertNull(result)
    }

    @Test
    fun `standard BCS zip file is parsed as ManagedBcs`() {
        val dir = tempFolder.newFolder("hmmsim")
        val name = FilenameCodec.encodeBcsPack("test_pack", "1.2.0", hidden = true)
        File(dir, name).writeText("dummy")

        val result = HmmsimInventoryManager.scanDirectory(dir, GamePlatform.HMMSIM)!!
        assertEquals(1, result.size)
        val bcs = result[0] as ParsedLocalFile.ManagedBcs
        assertEquals("test_pack", bcs.packId)
        assertEquals(Version("1.2.0"), bcs.version)
        assertEquals(GamePlatform.HMMSIM, bcs.platform)
    }

    @Test
    fun `train-switch zip is parsed as SwitchedRoute`() {
        val dir = tempFolder.newFolder("hmmsim")
        val name = FilenameCodec.encodeBctPack("parent_route", listOf("TrainA", "TrainB"), hidden = true)
        File(dir, name).writeText("dummy")

        val result = HmmsimInventoryManager.scanDirectory(dir, GamePlatform.HMMSIM)!!
        assertEquals(1, result.size)
        val switched = result[0] as ParsedLocalFile.SwitchedRoute
        assertEquals("parent_route", switched.parentPackId)
    }

    @Test
    fun `plain zip without BCS encoding is UnmanagedExternal`() {
        val dir = tempFolder.newFolder("hmmsim")
        File(dir, "MyCustomRoute.zip").writeText("dummy")

        val result = HmmsimInventoryManager.scanDirectory(dir, GamePlatform.HMMSIM)!!
        assertEquals(1, result.size)
        assertTrue(result[0] is ParsedLocalFile.UnmanagedExternal)
    }

    @Test
    fun `part and tmp files are ignored`() {
        val dir = tempFolder.newFolder("hmmsim")
        File(dir, "download.zip.part").writeText("partial")
        File(dir, "temp.zip.tmp").writeText("temp")
        File(dir, "valid.zip").writeText("real")

        val result = HmmsimInventoryManager.scanDirectory(dir, GamePlatform.HMMSIM)!!
        assertEquals(1, result.size)
        assertEquals("valid.zip", (result[0] as ParsedLocalFile.UnmanagedExternal).displayName)
    }

    @Test
    fun `hidden non-zip files are ignored`() {
        val dir = tempFolder.newFolder("hmmsim")
        File(dir, ".nomedia").writeText("")
        File(dir, ".bcs_identity").writeText("encrypted")
        File(dir, ".bcs_id_v2").writeBytes(byteArrayOf(1, 2, 3))

        val result = HmmsimInventoryManager.scanDirectory(dir, GamePlatform.HMMSIM)!!
        assertTrue(result.isEmpty())
    }

    @Test
    fun `directories are ignored`() {
        val dir = tempFolder.newFolder("hmmsim")
        File(dir, "subdir.zip").mkdir()

        val result = HmmsimInventoryManager.scanDirectory(dir, GamePlatform.HMMSIM)!!
        assertTrue(result.isEmpty())
    }

    @Test
    fun `HL platform is assigned correctly`() {
        val dir = tempFolder.newFolder("hsroutes")
        File(dir, "route.zip").writeText("content")

        val result = HmmsimInventoryManager.scanDirectory(dir, GamePlatform.HMMSIM_LEGACY)!!
        assertEquals(1, result.size)
        assertEquals(GamePlatform.HMMSIM_LEGACY, (result[0] as ParsedLocalFile.UnmanagedExternal).platform)
    }

    @Test
    fun `unhidden legacy BCS file is still scanned as a managed pack`() {
        val dir = tempFolder.newFolder("hsroutes-visible")
        val name = FilenameCodec.encodeBcsPack("route", "1.2.3", hidden = false)
        File(dir, name).writeText("dummy")

        val result = HmmsimInventoryManager.scanDirectory(dir, GamePlatform.HMMSIM_LEGACY)!!

        assertEquals(1, result.size)
        val bcs = result.single() as ParsedLocalFile.ManagedBcs
        assertEquals("route", bcs.packId)
        assertEquals(Version("1.2.3"), bcs.version)
        assertTrue(bcs.file.name.startsWith(FilenameCodec.BCS_PREFIX))
        org.junit.Assert.assertFalse(bcs.file.name.startsWith("."))
    }

    // ── LocalInventory.from aggregation ────────────────────────────────

    @Test
    fun `multiple versions of same pack - highest is active`() {
        val dir = tempFolder.newFolder("hmmsim")
        File(dir, FilenameCodec.encodeBcsPack("pk", "1.0.0", hidden = true)).writeText("old")
        File(dir, FilenameCodec.encodeBcsPack("pk", "2.0.0", hidden = true)).writeText("new")
        File(dir, FilenameCodec.encodeBcsPack("pk", "1.5.0", hidden = true)).writeText("mid")

        val files = HmmsimInventoryManager.scanDirectory(dir, GamePlatform.HMMSIM)!!
        val inventory = LocalInventory.from(files)

        val key = PackPlatformKey("pk", GamePlatform.HMMSIM)
        assertEquals(3, inventory.bcsGrouped[key]?.size)
        assertEquals(Version("2.0.0"), inventory.activeVersions[key]?.version)
        // Sorted descending
        val versions = inventory.bcsGrouped[key]!!.map { it.version }
        assertEquals(listOf(Version("2.0.0"), Version("1.5.0"), Version("1.0.0")), versions)
    }

    @Test
    fun `same packId different platforms are separate groups`() {
        val h2Dir = tempFolder.newFolder("h2")
        val hlDir = tempFolder.newFolder("hl")
        File(h2Dir, FilenameCodec.encodeBcsPack("pk", "1.0.0", hidden = true)).writeText("h2")
        File(hlDir, FilenameCodec.encodeBcsPack("pk", "2.0.0", hidden = false)).writeText("hl")

        val h2Files = HmmsimInventoryManager.scanDirectory(h2Dir, GamePlatform.HMMSIM)!!
        val hlFiles = HmmsimInventoryManager.scanDirectory(hlDir, GamePlatform.HMMSIM_LEGACY)!!
        val inventory = LocalInventory.from(h2Files + hlFiles)

        assertEquals(2, inventory.activeVersions.size)
        assertEquals(
            Version("1.0.0"),
            inventory.activeVersions[PackPlatformKey("pk", GamePlatform.HMMSIM)]?.version,
        )
        assertEquals(
            Version("2.0.0"),
            inventory.activeVersions[PackPlatformKey("pk", GamePlatform.HMMSIM_LEGACY)]?.version,
        )
    }

    @Test
    fun `mixed file types are categorised correctly`() {
        val dir = tempFolder.newFolder("mixed")
        File(dir, FilenameCodec.encodeBcsPack("route1", "1.0", hidden = true)).writeText("bcs")
        File(dir, FilenameCodec.encodeBctPack("route1", listOf("TrainX"), hidden = true)).writeText("bct")
        File(dir, "external_route.zip").writeText("ext")

        val files = HmmsimInventoryManager.scanDirectory(dir, GamePlatform.HMMSIM)!!
        val inventory = LocalInventory.from(files)

        assertEquals(1, inventory.activeVersions.size)
        assertEquals(1, inventory.switchedRoutes.size)
        assertEquals(1, inventory.unmanagedFiles.size)
        assertEquals(3, inventory.allFiles.size)
    }
}
