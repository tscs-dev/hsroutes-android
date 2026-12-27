package me.zincbox.tscs.data.transfer

import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.storage.FilenameCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PackInstallPreparationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `pre-install cleanup removes every BCS version including an existing target spelling`() {
        val dir = tempFolder.newFolder("Hmmsim")
        val oldVersionName = FilenameCodec.encodeBcsPack("DLMTR-2", "1.0.2", hidden = true)
        val targetName = FilenameCodec.encodeBcsPack("DLMTR-2", "1.0.3", hidden = true)
        val oldVersion = File(dir, oldVersionName).apply { writeText("old") }
        val existingTarget = File(dir, targetName).apply { writeText("also-old") }
        val otherPack = File(dir, FilenameCodec.encodeBcsPack("OTHER", "1.0.2", hidden = true))
            .apply { writeText("other") }
        val switched = File(dir, FilenameCodec.encodeBctPack("DLMTR-2", listOf("trainA"), hidden = true))
            .apply { writeText("switched") }
        val nomedia = File(dir, ".nomedia").apply { writeText("") }
        val intendedTarget = File(dir, FilenameCodec.encodeBcsPack("DLMTR-2", "1.0.3", hidden = true))

        val deleted = deleteExistingPackVersionsBeforeInstall(
            dir = dir,
            platform = GamePlatform.HMMSIM,
            packId = "DLMTR-2",
            targetPath = intendedTarget,
        )

        assertEquals(setOf("1.0.2", "1.0.3"), deleted.map { it.version.toString() }.toSet())
        assertFalse(oldVersion.exists())
        assertFalse(existingTarget.exists())
        assertFalse(intendedTarget.exists())
        assertTrue(otherPack.exists())
        assertTrue(switched.exists())
        assertTrue(nomedia.exists())
    }

    @Test
    fun `pre-install cleanup is a no-op when no version of the pack exists`() {
        val dir = tempFolder.newFolder("clean-Hmmsim")
        val targetPath = File(dir, FilenameCodec.encodeBcsPack("DLMTR-2", "1.0.3", hidden = true))

        val deleted = deleteExistingPackVersionsBeforeInstall(
            dir = dir,
            platform = GamePlatform.HMMSIM,
            packId = "DLMTR-2",
            targetPath = targetPath,
        )

        assertTrue(deleted.isEmpty())
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `pre-install cleanup removes both hidden and visible spellings of the same pack`() {
        val dir = tempFolder.newFolder("mixed-prefix")
        val hiddenOld = File(dir, FilenameCodec.encodeBcsPack("DLMTR-2", "1.0.2", hidden = true))
            .apply { writeText("old-hidden") }
        val visibleNew = File(dir, FilenameCodec.encodeBcsPack("DLMTR-2", "1.0.3", hidden = false))
            .apply { writeText("new-visible") }
        val target = File(dir, FilenameCodec.encodeBcsPack("DLMTR-2", "1.0.4", hidden = false))

        val deleted = deleteExistingPackVersionsBeforeInstall(
            dir = dir,
            platform = GamePlatform.HMMSIM,
            packId = "DLMTR-2",
            targetPath = target,
        )

        assertEquals(setOf("1.0.2", "1.0.3"), deleted.map { it.version.toString() }.toSet())
        assertFalse(hiddenOld.exists())
        assertFalse(visibleNew.exists())
        assertFalse(target.exists())
    }
}
