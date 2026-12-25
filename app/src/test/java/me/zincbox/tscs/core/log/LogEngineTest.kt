package me.zincbox.tscs.core.log

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class LogEngineTest {

    private class RecordingSink(
        @Volatile var minLevel: LogLevel = LogLevel.DEBUG,
    ) : LogSink {
        val records = CopyOnWriteArrayList<LogRecord>()

        override fun isEnabled(level: LogLevel): Boolean = level.isAtLeast(minLevel)
        override fun write(record: LogRecord) {
            records += record
        }
    }

    @After
    fun tearDown() {
        AppLog.replaceEngine(null)
    }

    @Test
    fun `logger routes slf4j style calls to sinks`() {
        val sink = RecordingSink()
        AppLog.replaceEngine(LogEngine(listOf(sink)))
        val log = AppLog.logger<LogEngineTest>()

        log.debug("value={}", 42)
        log.info("failed: {}", "x", IllegalStateException("first"))
        log.warn("with exception", IllegalArgumentException("second"))
        log.error("lone {}", IllegalStateException("third"))

        AppLog.replaceEngine(null)

        assertEquals(4, sink.records.size)
        assertEquals(LogLevel.DEBUG, sink.records[0].level)
        assertEquals(LogEngineTest::class.java.name, sink.records[0].loggerName)
        assertEquals("value=42", sink.records[0].message)
        assertNull(sink.records[0].throwable)

        assertEquals("failed: x", sink.records[1].message)
        assertEquals("first", sink.records[1].throwable?.message)

        assertEquals("with exception", sink.records[2].message)
        assertEquals("second", sink.records[2].throwable?.message)

        assertEquals("lone {}", sink.records[3].message)
        assertEquals("third", sink.records[3].throwable?.message)
        assertSame(IllegalStateException::class.java, sink.records[3].throwable!!::class.java)
    }

    @Test
    fun `respects per sink minimum level`() {
        val sink = RecordingSink(minLevel = LogLevel.INFO)
        AppLog.replaceEngine(LogEngine(listOf(sink)))
        val log = AppLog.logger("Tag")

        assertFalse(log.isDebugEnabled())
        assertTrue(log.isInfoEnabled())

        log.debug("hidden")
        log.info("shown")
        AppLog.replaceEngine(null)

        assertEquals(listOf("shown"), sink.records.map { it.message })
    }

    @Test
    fun `emits warn when bounded queue overflows`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val sink = object : LogSink {
            val records = CopyOnWriteArrayList<LogRecord>()
            @Volatile
            var blockNext = true

            override fun isEnabled(level: LogLevel): Boolean = true
            override fun write(record: LogRecord) {
                if (blockNext) {
                    blockNext = false
                    started.countDown()
                    release.await()
                }
                records += record
            }
        }

        AppLog.replaceEngine(LogEngine(listOf(sink), queueCapacity = 1))
        val log = AppLog.logger("DropTest")
        try {
            log.info("blocking")
            assertTrue(started.await(5, TimeUnit.SECONDS))
            log.info("queued")
            log.info("dropped-1")
            log.info("dropped-2")
        } finally {
            release.countDown()
            AppLog.replaceEngine(null)
        }

        assertTrue(sink.records.any { it.level == LogLevel.WARN && it.message.contains("Dropped") })
        assertTrue(sink.records.any { it.message == "queued" })
    }
}
