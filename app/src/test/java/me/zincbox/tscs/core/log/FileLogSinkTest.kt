package me.zincbox.tscs.core.log

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileLogSinkTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @After
    fun tearDown() {
        AppLog.replaceEngine(null)
    }

    @Test
    fun `writes formatted lines and throwable stack traces`() {
        val dir = tempFolder.newFolder("logs")
        val store = LogSessionStore(dir)
        val sink = FileLogSink(store, store.createSessionId(), maxSessionBytes = 1024 * 1024)
        assertFalse(sink.file.exists())

        AppLog.replaceEngine(LogEngine(listOf(sink)))
        val log = AppLog.logger("TestTag")
        log.debug("hello {}", "world")
        log.warn("line1\nline2")
        log.error("failed", IllegalStateException("boom"))
        AppLog.replaceEngine(null)

        assertTrue(sink.file.exists())
        val lines = sink.file.readLines()
        assertTrue(Regex("""^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}[+-]\d{2}:\d{2} DEBUG \[[^]]+] TestTag - hello world$""").matches(lines[0]))
        assertTrue(lines[1].endsWith("WARN  [${Thread.currentThread().name}] TestTag - line1\\nline2"))
        assertTrue(lines[2].endsWith("ERROR [${Thread.currentThread().name}] TestTag - failed"))
        assertTrue(lines.any { it.startsWith("java.lang.IllegalStateException: boom") })
        assertTrue(lines.any { it.trimStart().startsWith("at ") })
    }

    @Test
    fun `accounts for existing file size before accepting the first record`() {
        val dir = tempFolder.newFolder("logs")
        val store = LogSessionStore(dir)
        val sessionId = store.createSessionId()
        val file = store.currentSessionFile(sessionId)
        file.writeText("x".repeat(400))

        val sink = FileLogSink(store, sessionId, maxSessionBytes = 300)
        AppLog.replaceEngine(LogEngine(listOf(sink)))
        AppLog.logger("ExistingFile").info("must not be appended")
        AppLog.replaceEngine(null)

        val content = file.readText()
        assertFalse(content.contains("must not be appended"))
        assertTrue(content.contains("Log file size limit reached"))
    }

    @Test
    fun `stops writing after size limit and appends one INFO marker`() {
        val dir = tempFolder.newFolder("logs")
        val store = LogSessionStore(dir)
        val sink = FileLogSink(store, store.createSessionId(), maxSessionBytes = 300)

        AppLog.replaceEngine(LogEngine(listOf(sink)))
        val log = AppLog.logger("LimitTest")
        for (i in 0 until 20) {
            log.info("record number $i with some padding text")
        }
        log.info("after-limit-must-not-appear")
        AppLog.replaceEngine(null)

        val content = sink.file.readText()
        assertEquals(1, Regex("Log file size limit reached").findAll(content).count())
        assertFalse(content.contains("after-limit-must-not-appear"))
        assertTrue(content.contains("stopping writes for session"))
    }

    @Test
    fun `abbreviates app package prefix in formatted logger names`() {
        assertEquals(
            "m.z.t.data.telemetry.Telemetry",
            LogFormatter.formatLoggerName("me.zincbox.tscs.data.telemetry.Telemetry"),
        )
        assertEquals("m.z.t", LogFormatter.formatLoggerName("me.zincbox.tscs"))
        assertEquals(
            "com.example.Other",
            LogFormatter.formatLoggerName("com.example.Other"),
        )
        assertEquals(
            "me.zincbox.tscsx.Other",
            LogFormatter.formatLoggerName("me.zincbox.tscsx.Other"),
        )
    }

    @Test
    fun `clearActiveFile deletes current session and allows subsequent writes`() {
        val dir = tempFolder.newFolder("logs")
        val store = LogSessionStore(dir)
        val sink = FileLogSink(store, store.createSessionId(), maxSessionBytes = 1024 * 1024)

        AppLog.replaceEngine(LogEngine(listOf(sink)))
        AppLog.logger("ClearTest").info("before clear")
        AppLog.replaceEngine(null)
        assertTrue(sink.file.exists())

        sink.clearActiveFile()
        assertFalse(sink.file.exists())

        AppLog.replaceEngine(LogEngine(listOf(sink)))
        AppLog.logger("ClearTest").info("after clear")
        AppLog.replaceEngine(null)

        val content = sink.file.readText()
        assertTrue(content.contains("after clear"))
        assertFalse(content.contains("before clear"))
    }
}
