package me.zincbox.tscs.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipInspectionCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // ── Helper: build a ZIP from entry name list ───────────────────────

    private fun buildZip(vararg entryNames: String): File {
        val file = tempFolder.newFile("test_${System.nanoTime()}.zip")
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            for (name in entryNames) {
                zos.putNextEntry(ZipEntry(name))
                zos.write("dummy".toByteArray())
                zos.closeEntry()
            }
        }
        return file
    }

    // ── Valid Hmmsim pack (all 4 conditions met) ───────────────────────

    @Test
    fun `valid pack with no route-level manifest - switch allowed`() {
        val zip = buildZip(
            "railway/object/something.x",
            "train/SeriesE233/model.x",
            "railway/route/SomeRoute.csv",
            "routes.txt",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertTrue(result.isValidHmmsimPack)
        assertTrue(result.canSwitchTrain)
        assertEquals(listOf("SeriesE233"), result.trainFolders)
    }

    @Test
    fun `valid pack with author restriction - switch disallowed`() {
        val zip = buildZip(
            "railway/object/something.x",
            "train/SeriesE233/model.x",
            "railway/route/SomeRoute.csv",
            "routes.txt",
            "railway/route/routes.txt",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertTrue(result.isValidHmmsimPack)
        assertFalse(result.canSwitchTrain)
    }

    // ── Missing conditions ─────────────────────────────────────────────

    @Test
    fun `missing object dir`() {
        val zip = buildZip(
            "train/SeriesE233/model.x",
            "railway/route/SomeRoute.csv",
            "routes.txt",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertFalse(result.isValidHmmsimPack)
        assertFalse(result.canSwitchTrain)
    }

    @Test
    fun `missing train dir`() {
        val zip = buildZip(
            "railway/object/something.x",
            "railway/route/SomeRoute.csv",
            "routes.txt",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertFalse(result.isValidHmmsimPack)
        assertTrue(result.trainFolders.isEmpty())
    }

    @Test
    fun `missing route dir`() {
        val zip = buildZip(
            "railway/object/something.x",
            "train/SeriesE233/model.x",
            "routes.txt",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertFalse(result.isValidHmmsimPack)
    }

    @Test
    fun `missing root routes-txt`() {
        val zip = buildZip(
            "railway/object/something.x",
            "train/SeriesE233/model.x",
            "railway/route/SomeRoute.csv",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertFalse(result.isValidHmmsimPack)
    }

    // ── Train folder collection ────────────────────────────────────────

    @Test
    fun `multiple train folders collected and sorted`() {
        val zip = buildZip(
            "railway/object/obj.x",
            "train/TypeB/model.x",
            "train/TypeA/model.x",
            "train/TypeA/texture.png",
            "train/TypeC/sub/deep.x",   // depth > 1 → not collected
            "railway/route/route.csv",
            "routes.txt",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertEquals(listOf("TypeA", "TypeB"), result.trainFolders)
    }

    // ── Case insensitivity ─────────────────────────────────────────────

    @Test
    fun `case insensitive directory matching`() {
        val zip = buildZip(
            "Railway/Object/item.x",
            "Train/Express/model.x",
            "Railway/Route/line.csv",
            "Routes.txt",           // root-level, uppercase first char
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertTrue(result.isValidHmmsimPack)
        assertTrue(result.canSwitchTrain)
    }

    // ── Empty ZIP ──────────────────────────────────────────────────────

    @Test
    fun `empty zip`() {
        val file = tempFolder.newFile("empty.zip")
        ZipOutputStream(FileOutputStream(file)).use { /* no entries */ }
        val result = ZipInspectionCache.inspectZip(file) as ZipInspectResult.Inspected
        assertFalse(result.isValidHmmsimPack)
    }

    // ── Backslash normalisation ────────────────────────────────────────

    @Test
    fun `backslash separators are normalised`() {
        val zip = buildZip(
            "railway\\object\\item.x",
            "train\\Express\\model.x",
            "railway\\route\\line.csv",
            "routes.txt",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertTrue(result.isValidHmmsimPack)
    }
}
