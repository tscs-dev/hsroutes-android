package me.zincbox.tscs.core.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.GZIPInputStream

class LogSessionStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `rotates old sessions to gzip and keeps newest seven plus active`() {
        val dir = tempFolder.newFolder("logs")
        for (id in 100L..110L) {
            File(dir, "session-$id.log").writeText("content-$id\n")
        }

        val store = LogSessionStore(dir, retainedSessions = 8)
        store.rotateAndPrune(activeSessionId = 500)

        val sessions = store.listSessions()
        assertEquals((110L downTo 104L).toList(), sessions.map { it.sessionId })
        assertTrue(sessions.all { it.compressed })
        assertFalse(File(dir, "session-100.log").exists())
        assertFalse(File(dir, "session-103.log").exists())
        assertFalse(File(dir, "session-104.log").exists())
        assertTrue(File(dir, "session-104.log.gz").exists())

        assertEquals("content-110\n", readGzip(File(dir, "session-110.log.gz")))
    }

    @Test
    fun `leaves active session raw and repairs duplicate raw and archive pairs`() {
        val dir = tempFolder.newFolder("logs")
        val active = File(dir, "session-1.log").apply { writeText("active-session\n") }
        File(dir, "session-2.log").writeText("old-raw\n")
        File(dir, "session-2.log.gz").writeBytes(byteArrayOf(1, 2, 3))
        val tmp = File(dir, "session-2.log.gz.tmp").apply { writeText("partial") }

        val store = LogSessionStore(dir, retainedSessions = 8)
        store.rotateAndPrune(activeSessionId = 1)

        assertTrue(active.exists())
        assertEquals("active-session\n", active.readText())
        assertFalse(File(dir, "session-2.log").exists())
        assertTrue(File(dir, "session-2.log.gz").exists())
        assertEquals("old-raw\n", readGzip(File(dir, "session-2.log.gz")))
        assertFalse(tmp.exists())
    }

    @Test
    fun `prefers raw session file when raw and archive coexist`() {
        val dir = tempFolder.newFolder("logs")
        File(dir, "session-5.log").writeText("raw")
        File(dir, "session-5.log.gz").writeBytes(byteArrayOf(1, 2, 3, 4, 5))

        val store = LogSessionStore(dir)
        val sessions = store.listSessions()
        assertEquals(1, sessions.size)
        assertFalse(sessions[0].compressed)
        assertEquals(3L, sessions[0].sizeBytes)
        assertEquals(3L, store.totalBytes())
    }

    @Test
    fun `creates session ids that sort after existing sessions`() {
        val dir = tempFolder.newFolder("logs")
        val futureId = System.currentTimeMillis() + 60_000
        File(dir, "session-$futureId.log.gz").writeBytes(byteArrayOf(1))

        val store = LogSessionStore(dir)
        assertEquals(futureId + 1, store.createSessionId())
    }

    @Test
    fun `reports total size and clears archived sessions while keeping active`() {
        val dir = tempFolder.newFolder("logs")
        File(dir, "session-1.log").writeText("12345")
        File(dir, "session-2.log.gz").writeText("123")
        val store = LogSessionStore(dir)

        assertEquals(8L, store.totalBytes())
        store.clear(activeSessionId = 1)
        assertEquals(listOf(1L), store.listSessions().map { it.sessionId })
        assertEquals(5L, store.totalBytes())

        store.clear(activeSessionId = 999)
        assertTrue(store.listSessions().isEmpty())
        assertEquals(0L, store.totalBytes())
    }

    private fun readGzip(file: File): String =
        GZIPInputStream(file.inputStream()).bufferedReader().use { it.readText() }
}
