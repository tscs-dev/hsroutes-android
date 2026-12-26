package me.zincbox.tscs.core.storage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TempFileSafetyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `inside downloads path is accepted and deleted`() {
        val downloads = tempFolder.newFolder("downloads")
        val part = File(downloads, "test.part").apply { writeText("x") }
        assertTrue(isPathInsideDownloadsDir(part.absolutePath, downloads))
        assertTrue(deleteDownloadTempFile(part.absolutePath, downloads))
        assertFalse(part.exists())
    }

    @Test
    fun `dotdot and outside paths are rejected without deleting`() {
        val downloads = tempFolder.newFolder("downloads")
        val outside = tempFolder.newFile("evil.part")
        val escaped = "${downloads.absolutePath}/../evil.part"
        val samePrefix = tempFolder.newFile("downloads_evil.part")

        assertFalse(isPathInsideDownloadsDir(escaped, downloads))
        assertFalse(deleteDownloadTempFile(escaped, downloads))
        assertFalse(isPathInsideDownloadsDir(outside.absolutePath, downloads))
        assertFalse(deleteDownloadTempFile(outside.absolutePath, downloads))
        assertFalse(isPathInsideDownloadsDir(samePrefix.absolutePath, downloads))

        assertTrue(outside.exists())
        assertTrue(samePrefix.exists())
    }
}
