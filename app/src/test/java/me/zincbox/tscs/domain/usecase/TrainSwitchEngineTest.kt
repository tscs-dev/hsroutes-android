package me.zincbox.tscs.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class TrainSwitchEngineTest {

    @get:Rule
    val tmpFolder = TemporaryFolder()

    // ── rewriteRouteContent: With namespace state machine ────────

    @Test
    fun `basic train_folder replacement`() {
        val input = "train.folder (OldTrain),something.else,"
        val result = TrainSwitchEngine.rewriteRouteContent(input, "NewTrain")
        assertTrue(result.contains("train.folder (NewTrain)"))
        assertFalse(result.contains("OldTrain"))
        assertTrue(result.contains("something.else"))
    }

    @Test
    fun `train_file also replaced`() {
        val input = "train.file (OldTrain\\config.ini),"
        val result = TrainSwitchEngine.rewriteRouteContent(input, "NewTrain")
        assertTrue(result.contains("train.folder (NewTrain)"))
        assertFalse(result.contains("train.file"))
    }

    @Test
    fun `With namespace dot-prefix expansion`() {
        val input = "With Train,\n.folder (OldTrain),\n.file (OldTrain\\config),"
        val result = TrainSwitchEngine.rewriteRouteContent(input, "NewTrain")
        assertTrue(result.contains("train.folder (NewTrain)"))
        // Both .folder and .file under "With Train" should be rewritten
        val count = result.windowed("train.folder (NewTrain)".length)
            .count { it == "train.folder (NewTrain)" }
        assertEquals(2, count)
    }

    @Test
    fun `With namespace does not affect non-train commands`() {
        val input = "With Route,\n.Signal(3),\ntrain.folder (OldTrain),"
        val result = TrainSwitchEngine.rewriteRouteContent(input, "NewTrain")
        assertTrue(result.contains("With Route"))
        assertTrue(result.contains(".Signal(3)"))
        assertTrue(result.contains("train.folder (NewTrain)"))
    }

    @Test
    fun `namespace reset by new With`() {
        val input = "With Train,\n.folder (A),\nWith Route,\n.folder (B),"
        val result = TrainSwitchEngine.rewriteRouteContent(input, "NewTrain")
        // "With Train" → ".folder" → matches → rewritten
        // "With Route" → ".folder" → route.folder → NOT train → kept as is
        assertTrue(result.contains("train.folder (NewTrain)"))
        assertTrue(result.contains(".folder (B)"))
    }

    @Test
    fun `empty input returns empty`() {
        assertEquals("", TrainSwitchEngine.rewriteRouteContent("", "NewTrain"))
    }

    @Test
    fun `whitespace-only tokens are dropped`() {
        val input = "  ,  \n  ,  train.folder (X)  ,"
        val result = TrainSwitchEngine.rewriteRouteContent(input, "NewTrain")
        assertEquals("train.folder (NewTrain),", result)
    }

    @Test
    fun `comma-delimited route content`() {
        val input = "With Train,.folder (OldTrain),.file (OldTrain\\config)"
        val result = TrainSwitchEngine.rewriteRouteContent(input, "MyTrain")
        val parts = result.split(",").filter { it.isNotBlank() }
        assertEquals(3, parts.size)
        assertEquals("With Train", parts[0])
        assertEquals("train.folder (MyTrain)", parts[1])
        assertEquals("train.folder (MyTrain)", parts[2])
    }

    @Test
    fun `case insensitive With and Train commands`() {
        val input = "WITH TRAIN,\n.FOLDER (Old),\nTRAIN.FILE (Other),"
        val result = TrainSwitchEngine.rewriteRouteContent(input, "NewTrain")
        val count = result.lowercase().split("train.folder (newtrain)").size - 1
        assertEquals(2, count)
    }

    @Test
    fun `mixed delimiters CR LF comma`() {
        val input = "With Train\r.folder (A)\n.file (B),something"
        val result = TrainSwitchEngine.rewriteRouteContent(input, "X")
        assertTrue(result.contains("train.folder (X)"))
        assertTrue(result.contains("something"))
    }

    // ── Pure entry path helpers ─────────────────────────────────

    @Test
    fun `normalizeEntryPath normalizes separators and trims edges`() {
        assertEquals("railway/route/Test.csv", normalizeEntryPath("  /railway\\route\\Test.csv  "))
        assertEquals("train/default/train.dat", normalizeEntryPath("\\train/default/train.dat\\"))
    }

    @Test
    fun `routePathOf is case insensitive and preserves relative path case`() {
        assertEquals("Test.csv", routePathOf("Railway/Route/Test.csv"))
        assertEquals("Test.csv", routePathOf("railway\\route\\Test.csv"))
        assertEquals("Sub/Line.csv", routePathOf("RAILWAY/ROUTE/Sub/Line.csv"))
        assertEquals("", routePathOf("Railway/Route/"))
        assertNull(routePathOf("railway/other/Test.csv"))
        assertNull(routePathOf("routes.txt"))
    }

    // ── Streaming ZIP merge: entry set verification ────────────

    @Test
    fun `createTestZip helper produces valid zip`() {
        val zip = createTestRouteZip("route1.csv" to "content")
        val zf = ZipFile(zip)
        assertTrue(zf.entries().toList().isNotEmpty())
        zf.close()
    }

    @Test
    fun `ZIP comment matches prohibition text`() {
        // Verify the comment constant contains both Chinese and English prohibition text
        val commentField = TrainSwitchEngine::class.java.getDeclaredField("ZIP_COMMENT")
        commentField.isAccessible = true
        val comment = commentField.get(null) as String
        assertTrue("Should contain Chinese prohibition", comment.contains("严禁"))
        assertTrue("Should contain English prohibition", comment.contains("DO NOT PUBLISH"))
    }

    // ── Helper: create minimal test ZIP files ──────────────────

    private fun createTestRouteZip(vararg routeFiles: Pair<String, String>): File {
        val file = tmpFolder.newFile("route_${System.nanoTime()}.zip")
        ZipOutputStream(FileOutputStream(file)).use { out ->
            // railway/object/dummy
            out.putNextEntry(ZipEntry("railway/object/dummy.csv"))
            out.write("obj".toByteArray(StandardCharsets.UTF_8))
            out.closeEntry()

            // railway/route files
            for ((name, content) in routeFiles) {
                out.putNextEntry(ZipEntry("railway/route/$name"))
                out.write(content.toByteArray(StandardCharsets.UTF_8))
                out.closeEntry()
            }

            // train/default
            out.putNextEntry(ZipEntry("train/default/train.dat"))
            out.write("train_data".toByteArray(StandardCharsets.UTF_8))
            out.closeEntry()

            // routes.txt
            out.putNextEntry(ZipEntry("routes.txt"))
            out.write(routeFiles.joinToString("\n") { it.first }.toByteArray(StandardCharsets.UTF_8))
            out.closeEntry()
        }
        return file
    }
}
