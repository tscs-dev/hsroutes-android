package me.zincbox.tscs.core.log

enum class LogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR;

    fun isAtLeast(threshold: LogLevel): Boolean = ordinal >= threshold.ordinal
}

data class LogRecord(
    val timestampMillis: Long,
    val level: LogLevel,
    val loggerName: String,
    val message: String,
    val throwable: Throwable?,
    val threadName: String,
)

internal interface LogSink {
    fun isEnabled(level: LogLevel): Boolean
    fun write(record: LogRecord)
    fun flush() {}
    fun close() {}
}
