package me.zincbox.tscs.core.log

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Non-blocking log dispatcher: callers format the message (SLF4J semantics)
 * and enqueue records into a bounded queue; a single writer thread renders
 * file lines and performs all sink I/O.
 *
 * Each batch is flushed eagerly to minimize loss on abrupt process death;
 * an in-flight batch (up to [BATCH_SIZE] records) can still be lost on a
 * hard kill.
 */
internal class LogEngine(
    private val sinks: List<LogSink>,
    queueCapacity: Int = DEFAULT_QUEUE_CAPACITY,
) {
    private val capacity = queueCapacity.coerceAtLeast(1)
    private val queue = ArrayBlockingQueue<LogRecord>(capacity)
    private val dropped = AtomicInteger(0)
    private val running = AtomicBoolean(true)
    private val lifecycleLock = Any()
    private val writer: Thread

    init {
        writer = Thread({ writerLoop() }, "tscs-log-writer").apply {
            isDaemon = true
            start()
        }
    }

    fun isEnabled(level: LogLevel): Boolean =
        running.get() && sinks.any { it.isEnabled(level) }

    fun enqueue(record: LogRecord) {
        synchronized(lifecycleLock) {
            if (!running.get()) return
            if (!queue.offer(record)) {
                dropped.incrementAndGet()
            }
        }
    }

    fun flush() {
        flushSinks()
    }

    fun close() {
        val shouldClose = synchronized(lifecycleLock) { running.compareAndSet(true, false) }
        if (!shouldClose) return
        writer.interrupt()
        try {
            writer.join(CLOSE_TIMEOUT_MS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun writerLoop() {
        try {
            while (running.get()) {
                val first = try {
                    queue.take()
                } catch (_: InterruptedException) {
                    continue
                }
                val batch = ArrayList<LogRecord>(BATCH_SIZE)
                batch.add(first)
                queue.drainTo(batch, BATCH_SIZE - 1)

                writeDroppedNotice()
                for (record in batch) {
                    writeToSinks(record)
                }
                flushSinks()
            }
        } finally {
            running.set(false)
            writeDroppedNotice()
            while (true) {
                val record = queue.poll() ?: break
                writeToSinks(record)
            }
            flushSinks()
            closeSinks()
        }
    }

    private fun writeDroppedNotice() {
        val droppedCount = dropped.getAndSet(0)
        if (droppedCount <= 0) return
        writeToSinks(
            LogRecord(
                timestampMillis = System.currentTimeMillis(),
                level = LogLevel.WARN,
                loggerName = "AppLog",
                message = "Dropped $droppedCount log record(s): queue full (capacity $capacity)",
                throwable = null,
                threadName = Thread.currentThread().name,
            )
        )
    }

    private fun writeToSinks(record: LogRecord) {
        for (sink in sinks) {
            try {
                if (!sink.isEnabled(record.level)) continue
                sink.write(record)
            } catch (_: Exception) {
                // A faulty sink must not take down the logging thread.
            }
        }
    }

    private fun flushSinks() {
        for (sink in sinks) {
            try {
                sink.flush()
            } catch (_: Exception) {
                // Ignore sink flush failures.
            }
        }
    }

    private fun closeSinks() {
        for (sink in sinks) {
            try {
                sink.close()
            } catch (_: Exception) {
                // Ignore sink close failures.
            }
        }
    }

    private companion object {
        const val DEFAULT_QUEUE_CAPACITY = 4096
        const val BATCH_SIZE = 256
        const val CLOSE_TIMEOUT_MS = 5_000L
    }
}
