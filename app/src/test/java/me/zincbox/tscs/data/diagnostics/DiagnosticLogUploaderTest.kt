package me.zincbox.tscs.data.diagnostics

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class DiagnosticLogUploaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `buildLogZip stores session files at zip root with exact content`() {
        val session1 = tempFolder.newFile("session-1.log").apply { writeText("first line\n") }
        val session2 = tempFolder.newFile("session-2.log.gz").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val output = File(tempFolder.root, "logs.zip")

        buildLogZip(listOf(session1, session2), output)

        ZipFile(output).use { zip ->
            val entries = zip.entries().toList().map { it.name }.toSet()
            assertEquals(setOf("session-1.log", "session-2.log.gz"), entries)
            val first = zip.getInputStream(zip.getEntry("session-1.log")).use { it.readBytes() }
            assertArrayEquals("first line\n".toByteArray(), first)
            val second = zip.getInputStream(zip.getEntry("session-2.log.gz")).use { it.readBytes() }
            assertArrayEquals(byteArrayOf(1, 2, 3, 4), second)
        }
        output.delete()
    }

    @Test
    fun `buildLogUploadRequest encodes endpoint token and media type`() {
        val zip = tempFolder.newFile("logs.zip").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val request = buildLogUploadRequest(
            endpoint = "https://telemetry.example.com/",
            token = "  header.payload.signature  ",
            zipFile = zip,
        )

        assertEquals("https://telemetry.example.com/v2/logs/", request.url.toString())
        assertEquals("POST", request.method)
        assertEquals("Bearer header.payload.signature", request.header("Authorization"))
        val contentType = request.body?.contentType()
        assertNotNull(contentType)
        assertEquals("application/zip", contentType.toString())
        assertEquals(3L, request.body?.contentLength())
    }

    @Test
    fun `response code classification matches log upload contract`() {
        assertEquals(LogUploadOutcome.SUCCESS, logUploadOutcomeForCode(201))
        assertEquals(LogUploadOutcome.SUCCESS, logUploadOutcomeForCode(200))
        assertEquals(LogUploadOutcome.UNAUTHORIZED, logUploadOutcomeForCode(401))
        assertEquals(LogUploadOutcome.TOO_LARGE, logUploadOutcomeForCode(413))
        assertEquals(LogUploadOutcome.FAILED, logUploadOutcomeForCode(500))
        assertEquals(LogUploadOutcome.FAILED, logUploadOutcomeForCode(400))
        assertTrue(LogUploadOutcome.entries.none { it.name == "NO_ENDPOINT" })
    }

    @Test
    fun `cleanupOrphanLogZips deletes only leftover temp zip files`() {
        val orphan1 = tempFolder.newFile("diagnostic-logs-abc.zip")
        val orphan2 = tempFolder.newFile("diagnostic-logs-def.zip")
        val otherZip = tempFolder.newFile("backup.zip")
        val otherFile = tempFolder.newFile("diagnostic-logs-notes.txt")
        val subDir = tempFolder.newFolder("diagnostic-logs-dir.zip")

        cleanupOrphanLogZips(tempFolder.root)

        assertFalse(orphan1.exists())
        assertFalse(orphan2.exists())
        assertTrue(otherZip.exists())
        assertTrue(otherFile.exists())
        assertTrue(subDir.exists())
    }
}
