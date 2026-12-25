package me.zincbox.tscs.core.log

import android.util.Log

internal class LogcatSink(private val minLevel: LogLevel) : LogSink {

    override fun isEnabled(level: LogLevel): Boolean = level.isAtLeast(minLevel)

    override fun write(record: LogRecord) {
        val priority = when (record.level) {
            LogLevel.DEBUG -> Log.DEBUG
            LogLevel.INFO -> Log.INFO
            LogLevel.WARN -> Log.WARN
            LogLevel.ERROR -> Log.ERROR
        }
        val tag = record.loggerName.substringAfterLast('.').take(MAX_TAG_LENGTH)
        val text = buildString {
            append(record.message)
            record.throwable?.let { throwable ->
                append('\n')
                append(Log.getStackTraceString(throwable))
            }
        }
        for (line in text.split('\n')) {
            if (line.isEmpty()) {
                Log.println(priority, tag, "")
                continue
            }
            var start = 0
            while (start < line.length) {
                val end = minOf(start + MAX_CHUNK_LENGTH, line.length)
                Log.println(priority, tag, line.substring(start, end))
                start = end
            }
        }
    }

    private companion object {
        const val MAX_TAG_LENGTH = 23
        const val MAX_CHUNK_LENGTH = 4000
    }
}
