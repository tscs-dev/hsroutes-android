package me.zincbox.tscs.core.log

import java.io.File

/**
 * Process-wide logging facade with SLF4J-like ergonomics.
 *
 * Usage: `private val log = AppLog.logger<MyClass>()` (or `AppLog.logger("Tag")`).
 * Calls only format and enqueue; all file I/O happens on the log writer thread.
 */
object AppLog {

    data class LogStorageStats(val totalBytes: Long, val sessionCount: Int)

    @Volatile
    private var engine: LogEngine? = null
    @Volatile
    private var store: LogSessionStore? = null
    @Volatile
    private var fileSink: FileLogSink? = null
    @Volatile
    private var activeSessionId: Long? = null

    // Pre-init fallback: keep Logcat available for early startup or ContentProvider logs.
    private val fallbackEngine: LogEngine by lazy {
        LogEngine(listOf(LogcatSink(LogLevel.DEBUG)))
    }

    fun logger(name: String): Logger = Logger(name)

    inline fun <reified T> logger(): Logger = logger(T::class.java.name)

    fun isEnabled(level: LogLevel): Boolean = (engine ?: fallbackEngine).isEnabled(level)

    internal fun currentEngine(): LogEngine = engine ?: fallbackEngine

    fun init(
        logDirectory: File,
        logcatMinLevel: LogLevel,
        fileMinLevel: LogLevel,
        maxSessionBytes: Long = FileLogSink.DEFAULT_MAX_SESSION_BYTES,
        retainedSessions: Int = LogSessionStore.DEFAULT_RETAINED_SESSIONS,
    ) {
        synchronized(this) {
            if (engine != null) return
            val store = LogSessionStore(logDirectory, retainedSessions)
            val sessionId = store.createSessionId()
            val fileSink = FileLogSink(store, sessionId, maxSessionBytes, minLevel = fileMinLevel)
            this.store = store
            this.activeSessionId = sessionId
            this.fileSink = fileSink
            engine = LogEngine(listOf(fileSink, LogcatSink(logcatMinLevel)))
            Thread({ store.rotateAndPrune(sessionId) }, "tscs-log-rotate").apply {
                isDaemon = true
                start()
            }
        }
    }

    fun storageStats(): LogStorageStats {
        val currentStore = store ?: return LogStorageStats(0L, 0)
        val sessions = currentStore.listSessions()
        return LogStorageStats(sessions.sumOf { it.sizeBytes }, sessions.size)
    }

    /** Deletes the active session file and all archived sessions. */
    fun clearStoredLogs() {
        val currentStore = store ?: return
        fileSink?.clearActiveFile()
        val activeId = activeSessionId
        if (activeId != null) {
            currentStore.clear(activeId)
        } else {
            currentStore.clear(Long.MIN_VALUE)
        }
    }

    fun flush() {
        engine?.flush()
    }

    fun sessionFilesForUpload(): List<File> =
        store?.listSessions()?.sortedBy { it.sessionId }?.map { it.file } ?: emptyList()

    internal fun replaceEngine(newEngine: LogEngine?) {
        val previous = synchronized(this) {
            val old = engine
            engine = newEngine
            old
        }
        previous?.close()
    }
}
