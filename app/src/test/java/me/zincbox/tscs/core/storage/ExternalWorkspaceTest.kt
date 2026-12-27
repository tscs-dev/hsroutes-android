package me.zincbox.tscs.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Tests the atomic-move contract at the file level.
 * Full [ExternalWorkspace] integration requires an Android context;
 * these tests verify the underlying file-operation semantics.
 */
class ExternalWorkspaceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `renameTo succeeds within same directory`() {
        val dir = tempFolder.newFolder("mount")
        val source = File(dir, "source.zip").apply { writeText("content") }
        val target = File(dir, "target.zip")

        assertTrue(source.renameTo(target))
        assertTrue(target.exists())
        assertFalse(source.exists())
        assertEquals("content", target.readText())
    }

    @Test
    fun `production fallback copy syncs an open descriptor and then renames`() {
        val srcDir = tempFolder.newFolder("src")
        val dstDir = tempFolder.newFolder("dst")
        val source = File(srcDir, "data.zip").apply { writeText("payload-content") }
        val target = File(dstDir, "data.zip")

        val tmp = File(dstDir, "${target.name}.tmp")
        copyFileAndSync(source, tmp)
        assertTrue(tmp.renameTo(target))
        source.delete()

        assertTrue(target.exists())
        assertFalse(source.exists())
        assertEquals("payload-content", target.readText())
    }

    @Test
    fun `mkdirs creates nested parent directories`() {
        val base = tempFolder.newFolder("base")
        val nested = File(base, "sub/deep/dir")
        assertFalse(nested.exists())
        assertTrue(nested.mkdirs())
        assertTrue(nested.isDirectory)
    }
}
