package me.zincbox.tscs.core.log

/**
 * SLF4J-style logger subset: `debug`/`info`/`warn`/`error` with `{}`
 * placeholders and trailing throwable support.
 */
class Logger internal constructor(val name: String) {

    fun isDebugEnabled(): Boolean = AppLog.isEnabled(LogLevel.DEBUG)
    fun isInfoEnabled(): Boolean = AppLog.isEnabled(LogLevel.INFO)
    fun isWarnEnabled(): Boolean = AppLog.isEnabled(LogLevel.WARN)
    fun isErrorEnabled(): Boolean = AppLog.isEnabled(LogLevel.ERROR)

    fun debug(msg: String) = log(LogLevel.DEBUG, msg, null, null)
    fun debug(format: String, arg: Any?) = log(LogLevel.DEBUG, format, arrayOf(arg), null)
    fun debug(format: String, arg1: Any?, arg2: Any?) =
        log(LogLevel.DEBUG, format, arrayOf(arg1, arg2), null)
    fun debug(format: String, vararg arguments: Any?) =
        log(LogLevel.DEBUG, format, arguments, null)
    fun debug(msg: String, t: Throwable?) = log(LogLevel.DEBUG, msg, null, t)

    fun info(msg: String) = log(LogLevel.INFO, msg, null, null)
    fun info(format: String, arg: Any?) = log(LogLevel.INFO, format, arrayOf(arg), null)
    fun info(format: String, arg1: Any?, arg2: Any?) =
        log(LogLevel.INFO, format, arrayOf(arg1, arg2), null)
    fun info(format: String, vararg arguments: Any?) =
        log(LogLevel.INFO, format, arguments, null)
    fun info(msg: String, t: Throwable?) = log(LogLevel.INFO, msg, null, t)

    fun warn(msg: String) = log(LogLevel.WARN, msg, null, null)
    fun warn(format: String, arg: Any?) = log(LogLevel.WARN, format, arrayOf(arg), null)
    fun warn(format: String, arg1: Any?, arg2: Any?) =
        log(LogLevel.WARN, format, arrayOf(arg1, arg2), null)
    fun warn(format: String, vararg arguments: Any?) =
        log(LogLevel.WARN, format, arguments, null)
    fun warn(msg: String, t: Throwable?) = log(LogLevel.WARN, msg, null, t)

    fun error(msg: String) = log(LogLevel.ERROR, msg, null, null)
    fun error(format: String, arg: Any?) = log(LogLevel.ERROR, format, arrayOf(arg), null)
    fun error(format: String, arg1: Any?, arg2: Any?) =
        log(LogLevel.ERROR, format, arrayOf(arg1, arg2), null)
    fun error(format: String, vararg arguments: Any?) =
        log(LogLevel.ERROR, format, arguments, null)
    fun error(msg: String, t: Throwable?) = log(LogLevel.ERROR, msg, null, t)

    private fun log(
        level: LogLevel,
        msg: String,
        args: Array<out Any?>?,
        throwable: Throwable?,
    ) {
        val engine = AppLog.currentEngine()
        if (!engine.isEnabled(level)) return

        val message: String
        val effectiveThrowable: Throwable?
        if (args == null) {
            message = msg
            effectiveThrowable = throwable
        } else {
            val formatted = MessageFormatter.format(msg, args)
            message = formatted.message
            effectiveThrowable = throwable ?: formatted.throwable
        }
        engine.enqueue(
            LogRecord(
                timestampMillis = System.currentTimeMillis(),
                level = level,
                loggerName = name,
                message = message,
                throwable = effectiveThrowable,
                threadName = Thread.currentThread().name,
            )
        )
    }
}
