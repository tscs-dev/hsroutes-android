package me.zincbox.tscs.core.log

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Appends the current session to `<sessionId>.log`. The file is opened lazily
 * on the first record; once [maxSessionBytes] is reached, one INFO marker is
 * written and the sink stops accepting further writes for this session.
 */
internal class FileLogSink(
    private val store: LogSessionStore,
    val sessionId: Long,
    private val maxSessionBytes: Long = DEFAULT_MAX_SESSION_BYTES,
    private val minLevel: LogLevel = LogLevel.DEBUG,
) : LogSink {

    val file: File = store.currentSessionFile(sessionId)

    @Volatile
    private var stopped = false
    private val ioLock = Any()
    private var output: BufferedOutputStream? = null
    private var bytesWritten = 0L

    init {
        require(maxSessionBytes > 0) { "maxSessionBytes must be positive" }
    }

    override fun isEnabled(level: LogLevel): Boolean = !stopped && level.isAtLeast(minLevel)

    override fun write(record: LogRecord) {
        synchronized(ioLock) {
            if (stopped) return
            if (!ensureOpen()) {
                stopped = true
                return
            }
            val bytes = encodeLine(record)
            if (bytesWritten + bytes.size > maxSessionBytes) {
                writeLimitMarker()
                stop()
                return
            }
            try {
                output?.write(bytes)
                bytesWritten += bytes.size
            } catch (_: IOException) {
                stop()
            }
        }
    }

    override fun flush() {
        synchronized(ioLock) {
            if (stopped) return
            try {
                output?.flush()
            } catch (_: IOException) {
                stop()
            }
        }
    }

    override fun close() {
        synchronized(ioLock) {
            stop()
        }
    }

    /** Deletes the active session file and resets the sink so writing resumes lazily. */
    fun clearActiveFile() {
        synchronized(ioLock) {
            closeOutput()
            file.delete()
            bytesWritten = 0L
            stopped = false
        }
    }

    private fun writeLimitMarker() {
        if (output == null && !ensureOpen()) return
        val marker = LogRecord(
            timestampMillis = System.currentTimeMillis(),
            level = LogLevel.INFO,
            loggerName = "AppLog",
            message = "Log file size limit reached ($maxSessionBytes bytes); stopping writes for session $sessionId",
            throwable = null,
            threadName = Thread.currentThread().name,
        )
        try {
            val bytes = encodeLine(marker)
            output?.write(bytes)
            output?.flush()
            bytesWritten += bytes.size
        } catch (_: IOException) {
            // The limit marker is best-effort.
        }
    }

    private fun ensureOpen(): Boolean {
        if (output != null) return true
        return try {
            store.directory.mkdirs()
            val out = BufferedOutputStream(FileOutputStream(file, true), BUFFER_SIZE)
            bytesWritten = file.length()
            output = out
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun stop() {
        stopped = true
        closeOutput()
    }

    private fun closeOutput() {
        val out = output
        output = null
        try {
            out?.flush()
            out?.close()
        } catch (_: IOException) {
            // Closing a diagnostic log file must never propagate.
        }
    }

    private fun encodeLine(record: LogRecord): ByteArray =
        (LogFormatter.format(record) + "\n").toByteArray(Charsets.UTF_8)

    companion object {
        const val DEFAULT_MAX_SESSION_BYTES = 16L * 1024 * 1024

        private const val BUFFER_SIZE = 64 * 1024
    }
}

/** Renders a [LogRecord] as a logback-style single-line entry plus stack trace lines. */
internal object LogFormatter {

    private const val APP_PACKAGE_PREFIX = "me.zincbox.tscs"
    private const val SHORT_APP_PACKAGE_PREFIX = "m.z.t"

    private val timestampFormat =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx", Locale.ROOT)

    fun format(record: LogRecord): String = buildString {
        val timestamp = Instant.ofEpochMilli(record.timestampMillis).atZone(ZoneId.systemDefault())
        append(timestampFormat.format(timestamp))
        append(' ')
        append(record.level.name.padEnd(5))
        append(" [").append(record.threadName).append("] ")
        append(formatLoggerName(record.loggerName))
        append(" - ")
        append(escapeNewlines(record.message))
        record.throwable?.let { throwable ->
            append('\n')
            append(throwable.stackTraceToString().trimEnd())
        }
    }

    internal fun formatLoggerName(name: String): String = when {
        name == APP_PACKAGE_PREFIX -> SHORT_APP_PACKAGE_PREFIX
        name.startsWith("$APP_PACKAGE_PREFIX.") ->
            SHORT_APP_PACKAGE_PREFIX + name.removePrefix(APP_PACKAGE_PREFIX)
        else -> name
    }

    private fun escapeNewlines(message: String): String {
        if ('\n' !in message && '\r' !in message) return message
        return buildString(message.length + 16) {
            for (c in message) {
                when (c) {
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    else -> append(c)
                }
            }
        }
    }
}
