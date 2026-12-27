package me.zincbox.tscs.domain.usecase

import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.storage.FilenameCodec
import me.zincbox.tscs.core.storage.ParsedLocalFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TrainSwitchVisibilityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `switched route cleanup removes both hide-dot spellings and keeps unrelated files`() {
        val dir = tempFolder.newFolder("Hmmsim")
        val hidden = File(
            dir,
            FilenameCodec.encodeBctPack("route", listOf("TrainA"), hidden = true),
        ).apply { writeText("hidden") }
        val visible = File(
            dir,
            FilenameCodec.encodeBctPack("route", listOf("TrainA"), hidden = false),
        ).apply { writeText("visible") }
        val otherTrainSet = File(
            dir,
            FilenameCodec.encodeBctPack("route", listOf("TrainB"), hidden = true),
        ).apply { writeText("other") }
        val managedBcs = File(
            dir,
            FilenameCodec.encodeBcsPack("route", "1.0.0", hidden = true),
        ).apply { writeText("bcs") }
        val targetName = FilenameCodec.encodeBctPack("route", listOf("TrainA"), hidden = true)

        val deleted = deleteExistingSwitchedRouteBeforeInstall(dir, targetName)

        assertEquals(2, deleted.size)
        assertTrue(deleted.all { it.parentPackId == "route" })
        assertFalse(hidden.exists())
        assertFalse(visible.exists())
        assertTrue(otherTrainSet.exists())
        assertTrue(managedBcs.exists())
        assertTrue(FilenameCodec.parse(otherTrainSet, GamePlatform.HMMSIM) is ParsedLocalFile.SwitchedRoute)
    }
}
