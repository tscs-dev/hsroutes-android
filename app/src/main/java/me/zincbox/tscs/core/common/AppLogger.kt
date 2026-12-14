package me.zincbox.tscs.core.common

import me.zincbox.tscs.core.common.AppLogger.Companion.MAX_ENTRIES
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-memory ring-buffer diagnostic logger.
 *
 * Stores up to [MAX_ENTRIES] log entries that can be displayed in the
 * Splash checklist, SyncLogBottomSheet, and Settings diagnostics page.
 */
@Singleton
class AppLogger @Inject constructor() {

    enum class Level { DEBUG, INFO, WARN, ERROR }

    data class LogEntry(
        val timestamp: Long,
        val level: Level,
        val tag: String,
        val message: String,
    )

    private val buffer = ArrayDeque<LogEntry>()

    fun log(tag: String, message: String, level: Level = Level.INFO) {
        val entry = LogEntry(
            timestamp = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = message,
        )
        synchronized(buffer) {
            buffer.addLast(entry)
            while (buffer.size > MAX_ENTRIES) buffer.removeFirst()
        }
    }

    fun debug(tag: String, message: String) = log(tag, message, Level.DEBUG)
    fun info(tag: String, message: String) = log(tag, message, Level.INFO)
    fun warn(tag: String, message: String) = log(tag, message, Level.WARN)
    fun error(tag: String, message: String) = log(tag, message, Level.ERROR)

    /** Returns an immutable snapshot of all current entries. */
    fun snapshot(): List<LogEntry> = synchronized(buffer) { buffer.toList() }

    fun clear() = synchronized(buffer) { buffer.clear() }

    companion object {
        private const val MAX_ENTRIES = 2000
    }
}
