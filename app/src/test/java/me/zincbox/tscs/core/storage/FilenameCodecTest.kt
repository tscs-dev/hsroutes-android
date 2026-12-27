package me.zincbox.tscs.core.storage

import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.storage.FilenameCodec.BCS_CHANGETRAIN_PREFIX
import me.zincbox.tscs.core.storage.FilenameCodec.BCS_DELIMITER
import me.zincbox.tscs.core.storage.FilenameCodec.BCS_MAGIC_CHAR
import me.zincbox.tscs.core.storage.FilenameCodec.BCS_PREFIX
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FilenameCodecTest {

    // ── Encode / Decode round-trip (version-safe character set) ─────

    @Test
    fun `encode-decode round-trip for version strings`() {
        val versions = listOf("1.0", "1.2.3", "10.20.30", "0.0.1", "99.99.99")
        for (v in versions) {
            val encoded = FilenameCodec.encodeInvisibleString(v)
            val decoded = FilenameCodec.decodeInvisibleString(encoded)
            assertEquals("Round-trip failed for '$v'", v, decoded)
        }
    }

    @Test
    fun `encode produces 2 code-units per char for digits and dot`() {
        val encoded = FilenameCodec.encodeInvisibleString("1.0")
        // '1', '.', '0' → each 2 code-units = 6 total
        assertEquals(6, encoded.length)
    }

    @Test
    fun `encode produces 3 code-units per char for letters`() {
        val encoded = FilenameCodec.encodeInvisibleString("bcs")
        // 'b', 'c', 's' are ASCII >= 64 → each 3 code-units = 9 total
        assertEquals(9, encoded.length)
    }

    @Test
    fun `all encoded chars are zero-width`() {
        val encoded = FilenameCodec.encodeInvisibleString("1.2.3")
        for (c in encoded) {
            assertTrue("Char U+${c.code.toString(16)} is not in BCS_MAGIC_CHAR", c in BCS_MAGIC_CHAR)
        }
    }

    // ── Constant values ────────────────────────────────────────────

    @Test
    fun `BCS prefix contains only zero-width chars and no leading dot`() {
        assertTrue(BCS_PREFIX.isNotEmpty())
        assertEquals(9, BCS_PREFIX.length)
        assertTrue(BCS_PREFIX.none { it == '.' })
    }

    @Test
    fun `BCT prefix contains only zero-width chars and no leading dot`() {
        assertTrue(BCS_CHANGETRAIN_PREFIX.isNotEmpty())
        assertEquals(9, BCS_CHANGETRAIN_PREFIX.length)
        assertTrue(BCS_CHANGETRAIN_PREFIX.none { it == '.' })
    }

    @Test
    fun `BCS and BCT prefixes differ`() {
        assertNotEquals(BCS_PREFIX, BCS_CHANGETRAIN_PREFIX)
    }

    @Test
    fun `BCS_DELIMITER is U+202C`() {
        assertEquals('\u202C', BCS_DELIMITER)
    }

    // ── BCS filename encode + parse round-trip ─────────────────────

    @Test
    fun `encodeBcsPack produces parseable filename`() {
        val name = FilenameCodec.encodeBcsPack("test_pack_01", "1.2.3", hidden = true)
        val file = File("/fake/dir", name)
        val parsed = FilenameCodec.parse(file, GamePlatform.HMMSIM)

        assertTrue(parsed is ParsedLocalFile.ManagedBcs)
        val bcs = parsed as ParsedLocalFile.ManagedBcs
        assertEquals("test_pack_01", bcs.packId)
        assertEquals(Version("1.2.3"), bcs.version)
        assertEquals(GamePlatform.HMMSIM, bcs.platform)
    }

    @Test
    fun `hidden BCS filename starts with dot then prefix`() {
        val name = FilenameCodec.encodeBcsPack("mypack", "2.0", hidden = true)
        assertTrue(name.lowercase().startsWith(".$BCS_PREFIX"))
    }

    @Test
    fun `visible BCS filename starts with prefix and no dot`() {
        val name = FilenameCodec.encodeBcsPack("mypack", "2.0", hidden = false)
        assertTrue(name.startsWith(BCS_PREFIX))
        org.junit.Assert.assertFalse(name.startsWith("."))

        val parsed = FilenameCodec.parse(File("/fake/dir", name), GamePlatform.HMMSIM_LEGACY)
        assertTrue(parsed is ParsedLocalFile.ManagedBcs)
        assertEquals("mypack", (parsed as ParsedLocalFile.ManagedBcs).packId)
    }

    @Test
    fun `parse handles multiple versions of same pack`() {
        val name1 = FilenameCodec.encodeBcsPack("pk", "1.0", hidden = true)
        val name2 = FilenameCodec.encodeBcsPack("pk", "2.0", hidden = true)
        val p1 = FilenameCodec.parse(File("/d", name1), GamePlatform.HMMSIM) as ParsedLocalFile.ManagedBcs
        val p2 = FilenameCodec.parse(File("/d", name2), GamePlatform.HMMSIM) as ParsedLocalFile.ManagedBcs
        assertEquals("pk", p1.packId)
        assertEquals("pk", p2.packId)
        assertTrue(p2.version > p1.version)
    }

    // ── BCT filename encode + parse round-trip ─────────────────────

    @Test
    fun `encodeBctPack produces parseable filename`() {
        val name = FilenameCodec.encodeBctPack("route_line_1", listOf("TrainA", "TrainB"), hidden = true)
        val file = File("/fake/dir", name)
        val parsed = FilenameCodec.parse(file, GamePlatform.HMMSIM)

        assertTrue(parsed is ParsedLocalFile.SwitchedRoute)
        val bct = parsed as ParsedLocalFile.SwitchedRoute
        assertEquals("route_line_1", bct.parentPackId)
        assertTrue(bct.trainSummary.contains("TrainA"))
        assertTrue(bct.trainSummary.contains("TrainB"))
    }

    @Test
    fun `BCT filename has two leading spaces before parenthesis`() {
        val name = FilenameCodec.encodeBctPack("r1", listOf("T1"), hidden = true)
        // Split by delimiter and check the train segment
        val parts = name.substringBeforeLast('.').split(BCS_DELIMITER)
        // parts[2] should be "  (T1)"
        assertTrue("Train segment should start with two spaces", parts[2].startsWith("  ("))
    }

    @Test
    fun `BCT routeId is plain text, not encoded`() {
        val name = FilenameCodec.encodeBctPack("my_route", listOf("T1"), hidden = true)
        assertTrue(name.contains("my_route"))
    }

    // ── Unmanaged external ─────────────────────────────────────────

    @Test
    fun `plain zip parses as UnmanagedExternal`() {
        val file = File("/fake/dir", "some_route.zip")
        val parsed = FilenameCodec.parse(file, GamePlatform.HMMSIM_LEGACY)
        assertTrue(parsed is ParsedLocalFile.UnmanagedExternal)
        assertEquals("some_route.zip", (parsed as ParsedLocalFile.UnmanagedExternal).displayName)
        assertEquals(GamePlatform.HMMSIM_LEGACY, parsed.platform)
    }

    // ── unmanagedPackId ────────────────────────────────────────────

    @Test
    fun `unmanagedPackId strips zip extension`() {
        assertEquals("some_route", FilenameCodec.unmanagedPackId("some_route.zip"))
        assertEquals("Route v1.2", FilenameCodec.unmanagedPackId("Route v1.2.ZIP"))
        assertEquals("a.b", FilenameCodec.unmanagedPackId("a.b.zip"))
        assertEquals("noext", FilenameCodec.unmanagedPackId("noext"))
        assertEquals(".zip", FilenameCodec.unmanagedPackId(".zip"))
    }

    @Test
    fun `unmanagedPackId strips BCS invisible chars`() {
        val invisibles = String(BCS_MAGIC_CHAR) + BCS_DELIMITER
        val noisyName = "My${invisibles}Route${BCS_DELIMITER}.zip"
        assertEquals("MyRoute", FilenameCodec.unmanagedPackId(noisyName))
    }

    @Test
    fun `BCT filename round-trips with unmanaged-derived packId`() {
        val packId = FilenameCodec.unmanagedPackId("手装线路 1 号\u200B\u202C.zip")
        assertEquals("手装线路 1 号", packId)
        val name = FilenameCodec.encodeBctPack(packId, listOf("101系", "京急1000"), hidden = true)
        val parsed = FilenameCodec.parse(File("/d", name), GamePlatform.HMMSIM)
        assertTrue(parsed is ParsedLocalFile.SwitchedRoute)
        val bct = parsed as ParsedLocalFile.SwitchedRoute
        assertEquals("手装线路 1 号", bct.parentPackId)
        assertTrue(bct.trainSummary.contains("101系"))
        assertTrue(bct.trainSummary.contains("京急1000"))
    }

    // ── trimEncryptedName ──────────────────────────────────────────

    @Test
    fun `trimEncryptedName removes zero-width and delimiter chars`() {
        val name = "." + BCS_PREFIX + BCS_DELIMITER + "test_id" + BCS_DELIMITER
        val trimmed = FilenameCodec.trimEncryptedName(name)
        assertEquals("test_id", trimmed)
    }

    @Test
    fun `trimEncryptedName on empty string`() {
        assertEquals("", FilenameCodec.trimEncryptedName(""))
    }

    @Test
    fun `parse recognizes the same BCS version with or without the hide dot`() {
        val hiddenName = FilenameCodec.encodeBcsPack("same_pack", "1.2.3", hidden = true)
        val visibleName = FilenameCodec.encodeBcsPack("same_pack", "1.2.3", hidden = false)

        val hidden = FilenameCodec.parse(File("/d", hiddenName), GamePlatform.HMMSIM)
            as ParsedLocalFile.ManagedBcs
        val visible = FilenameCodec.parse(File("/d", visibleName), GamePlatform.HMMSIM_LEGACY)
            as ParsedLocalFile.ManagedBcs

        assertEquals(hiddenName.removePrefix("."), visibleName)
        assertEquals(hidden.packId, visible.packId)
        assertEquals(hidden.version, visible.version)
    }

    @Test
    fun `BCT visibility is also only a leading dot`() {
        val hidden = FilenameCodec.encodeBctPack("route", listOf("TrainA"), hidden = true)
        val visible = FilenameCodec.encodeBctPack("route", listOf("TrainA"), hidden = false)

        assertEquals(hidden.removePrefix("."), visible)
        org.junit.Assert.assertFalse(visible.startsWith("."))
        assertTrue(FilenameCodec.parse(File("/d", visible), GamePlatform.HMMSIM) is ParsedLocalFile.SwitchedRoute)
    }

    // ── Imported filename sanitization ─────────────────────────────

    @Test
    fun `sanitizes hidden and visible BCS names to a plain pack zip name`() {
        val hidden = FilenameCodec.encodeBcsPack("DLMTR-2", "1.0.2", hidden = true)
        val visible = hidden.removePrefix(".")

        assertEquals("DLMTR-2.zip", FilenameCodec.sanitizeImportedFileName(hidden))
        assertEquals("DLMTR-2.zip", FilenameCodec.sanitizeImportedFileName(visible))
    }

    @Test
    fun `sanitizes BCT names without leaving invisible chars or hide dot`() {
        val hidden = FilenameCodec.encodeBctPack("route", listOf("TrainA", "TrainB"), hidden = true)

        val sanitized = FilenameCodec.sanitizeImportedFileName(hidden)

        assertEquals("route  (TrainA, TrainB).zip", sanitized)
        org.junit.Assert.assertFalse(sanitized.startsWith("."))
        assertTrue(sanitized.none { it in BCS_MAGIC_CHAR || it == BCS_DELIMITER })
        assertTrue(FilenameCodec.parse(File("/d", sanitized), GamePlatform.HMMSIM) is ParsedLocalFile.UnmanagedExternal)
    }

    @Test
    fun `ordinary imported names are left untouched`() {
        assertEquals("My Route v1.zip", FilenameCodec.sanitizeImportedFileName("My Route v1.zip"))
        assertEquals("手装线路.zip", FilenameCodec.sanitizeImportedFileName("手装线路.zip"))
        assertEquals(".hidden-by-user.zip", FilenameCodec.sanitizeImportedFileName(".hidden-by-user.zip"))
    }

    @Test
    fun `import names with no visible basename fall back to a visible name`() {
        listOf(".zip", "..zip", "...zip", "   .zip").forEach { name ->
            assertEquals(name, "import.zip", FilenameCodec.sanitizeImportedFileName(name))
        }
    }

    // ── Path safety validation ─────────────────────────────────────

    @Test
    fun `isSafePathSegment rejects unsafe path segments`() {
        listOf("../x", "a/b", "a\\b", "", "   ", ".", "..", "a\u0000b").forEach { value ->
            org.junit.Assert.assertFalse("Should reject '$value'", FilenameCodec.isSafePathSegment(value))
        }
        assertTrue(FilenameCodec.isSafePathSegment("测试_pack-1"))
    }

    @Test
    fun `version validation accepts valid suffixes and rejects separators`() {
        assertTrue(FilenameCodec.isValidVersionForFile("1.0-beta"))
        assertTrue(FilenameCodec.isValidVersionForFile("2.3.4"))
        org.junit.Assert.assertFalse(FilenameCodec.isValidVersionForFile("1.0-../../x"))
        org.junit.Assert.assertFalse(FilenameCodec.isValidVersionForFile("abc"))
        org.junit.Assert.assertFalse(FilenameCodec.isValidVersionForFile("../1.0"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `encodeBcsPack rejects invalid packId`() {
        FilenameCodec.encodeBcsPack("../evil", "1.0", hidden = true)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `encodeBcsPack rejects invalid version`() {
        FilenameCodec.encodeBcsPack("pack", "1.0-x/y", hidden = true)
    }
}
