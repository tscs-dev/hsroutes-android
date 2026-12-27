package me.zincbox.tscs.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipInspectionCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // ── Helper: build a ZIP from entry name list ───────────────────────

    private fun buildZip(vararg entryNames: String, charset: Charset? = null): File {
        val file = tempFolder.newFile("test_${System.nanoTime()}.zip")
        val stream = if (charset == null) {
            ZipOutputStream(FileOutputStream(file))
        } else {
            ZipOutputStream(FileOutputStream(file), charset)
        }
        stream.use { zos ->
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
        assertTrue(result.isValidHmmsimBvePack)
        assertTrue(result.canSwitchTrain)
        assertEquals(listOf("SeriesE233"), result.trainFolders)
    }

    @Test
    fun `valid pack with legacy GBK readme entry name is accepted`() {
        val zip = buildZip(
            "railway/object/something.x",
            "train/SeriesE233/model.x",
            "railway/route/SomeRoute.csv",
            "routes.txt",
            "请阅读ReadMe.txt",
            charset = Charset.forName("GBK"),
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertTrue(result.isValidHmmsimBvePack)
        assertTrue(result.canSwitchTrain)
        assertEquals(listOf("SeriesE233"), result.trainFolders)
    }

    @Test
    fun `shift-jis train folder name is decoded via fallback charset`() {
        val folder = "ｱ 快速"
        val zip = buildZip(
            "railway/object/something.x",
            "train/$folder/model.x",
            "railway/route/SomeRoute.csv",
            "routes.txt",
            charset = Charset.forName("Shift_JIS"),
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertTrue(result.isValidHmmsimBvePack)
        assertEquals(listOf(folder), result.trainFolders)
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
        assertTrue(result.isValidHmmsimBvePack)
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
        assertFalse(result.isValidHmmsimBvePack)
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
        assertFalse(result.isValidHmmsimBvePack)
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
        assertFalse(result.isValidHmmsimBvePack)
    }

    @Test
    fun `missing root routes-txt`() {
        val zip = buildZip(
            "railway/object/something.x",
            "train/SeriesE233/model.x",
            "railway/route/SomeRoute.csv",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertFalse(result.isValidHmmsimBvePack)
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
        assertTrue(result.isValidHmmsimBvePack)
        assertTrue(result.canSwitchTrain)
    }

    // ── Empty ZIP ──────────────────────────────────────────────────────

    @Test
    fun `empty zip`() {
        val file = tempFolder.newFile("empty.zip")
        ZipOutputStream(FileOutputStream(file)).use { /* no entries */ }
        val result = ZipInspectionCache.inspectZip(file) as ZipInspectResult.Inspected
        assertFalse(result.isValidHmmsimBvePack)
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
        assertTrue(result.isValidHmmsimBvePack)
    }

    // ── Hmmsim 2 native format (Scenarios.txt) ─────────────────────────

    @Test
    fun `hmmsim2 native pack with Scenarios-txt is detected`() {
        val zip = buildZip(
            "Scenarios.txt",
            "Localization/English.txt",
            "Train/MyTrain/train.txt",
            "Scenario/Map.txt",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertTrue(result.isValidHmmsim2NativePack)
        assertFalse(result.isValidHmmsimBvePack)
        assertFalse(result.canSwitchTrain)
    }

    @Test
    fun `hmmsim2 native pack - case insensitive Scenarios-txt detection`() {
        val zip = buildZip(
            "scenarios.txt",
            "Train/SomeTrain/data.txt",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertTrue(result.isValidHmmsim2NativePack)
    }

    @Test
    fun `hmmsim2 native pack - nested Scenarios-txt is not detected`() {
        val zip = buildZip(
            "subdir/Scenarios.txt",
            "railway/object/obj.x",
            "train/TypeA/model.x",
            "railway/route/route.csv",
            "routes.txt",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertFalse(result.isValidHmmsim2NativePack)
        assertTrue(result.isValidHmmsimBvePack)
        assertTrue(result.canSwitchTrain)
    }

    @Test
    fun `hybrid pack with both BVE structure and Scenarios-txt - switch disallowed`() {
        val zip = buildZip(
            "Scenarios.txt",
            "railway/object/obj.x",
            "train/TypeA/model.x",
            "railway/route/route.csv",
            "routes.txt",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertTrue(result.isValidHmmsim2NativePack)
        assertTrue(result.isValidHmmsimBvePack)
        assertFalse(result.canSwitchTrain)
    }

    @Test
    fun `standard BVE pack without Scenarios-txt - not hmmsim2 native`() {
        val zip = buildZip(
            "railway/object/something.x",
            "train/SeriesE233/model.x",
            "railway/route/SomeRoute.csv",
            "routes.txt",
        )
        val result = ZipInspectionCache.inspectZip(zip) as ZipInspectResult.Inspected
        assertFalse(result.isValidHmmsim2NativePack)
        assertTrue(result.isValidHmmsimBvePack)
        assertTrue(result.canSwitchTrain)
    }
}
