package me.zincbox.tscs.core.log

import java.io.File

/**
 * Process-wide logging facade with SLF4J-like ergonomics.
 *
 * Usage: `private val log = AppLog.logger<MyClass>()` (or `AppLog.logger("Tag")`).
 * Calls only format and enqueue; all file I/O happens on the log writer thread.
 */
object AppLog {

    @Volatile
    private var engine: LogEngine? = null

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
            engine = LogEngine(listOf(fileSink, LogcatSink(logcatMinLevel)))
            Thread({ store.rotateAndPrune(sessionId) }, "tscs-log-rotate").apply {
                isDaemon = true
                start()
            }
        }
    }

    internal fun replaceEngine(newEngine: LogEngine?) {
        val previous = synchronized(this) {
            val old = engine
            engine = newEngine
            old
        }
        previous?.close()
    }
}
