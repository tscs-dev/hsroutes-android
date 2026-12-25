package me.zincbox.tscs.core.log

import java.util.IdentityHashMap

/**
 * Kotlin port of SLF4J's `MessageFormatter` (subset: `{}` placeholders,
 * trailing throwable extraction, escaping and array rendering).
 */
internal object MessageFormatter {

    data class Formatted(val message: String, val throwable: Throwable?)

    private const val ESCAPE_CHAR = '\\'

    fun format(pattern: String, arguments: Array<out Any?>): Formatted {
        val throwable = arguments.lastOrNull() as? Throwable
        val args: Array<out Any?> =
            if (throwable != null) arguments.copyOfRange(0, arguments.size - 1) else arguments
        return format(pattern, args, throwable)
    }

    private fun format(
        pattern: String,
        arguments: Array<out Any?>,
        throwable: Throwable?,
    ): Formatted {
        if (arguments.isEmpty()) return Formatted(pattern, throwable)

        val sb = StringBuilder(pattern.length + 64)
        var patternPos = 0
        var argIndex = 0

        while (argIndex < arguments.size) {
            val j = pattern.indexOf("{}", patternPos)
            if (j < 0) {
                if (patternPos == 0) return Formatted(pattern, throwable)
                sb.append(pattern, patternPos, pattern.length)
                return Formatted(sb.toString(), throwable)
            }
            val escaped = isEscaped(pattern, j)
            when {
                escaped && !isDoubleEscaped(pattern, j) -> {
                    sb.append(pattern, patternPos, j - 1)
                    sb.append('{')
                    patternPos = j + 1
                }
                escaped -> {
                    sb.append(pattern, patternPos, j - 1)
                    appendArgument(sb, arguments[argIndex], IdentityHashMap())
                    argIndex++
                    patternPos = j + 2
                }
                else -> {
                    sb.append(pattern, patternPos, j)
                    appendArgument(sb, arguments[argIndex], IdentityHashMap())
                    argIndex++
                    patternPos = j + 2
                }
            }
        }
        sb.append(pattern, patternPos, pattern.length)
        return Formatted(sb.toString(), throwable)
    }

    private fun isEscaped(pattern: String, braceIndex: Int): Boolean =
        braceIndex > 0 && pattern[braceIndex - 1] == ESCAPE_CHAR

    private fun isDoubleEscaped(pattern: String, braceIndex: Int): Boolean =
        braceIndex >= 2 && pattern[braceIndex - 2] == ESCAPE_CHAR

    private fun appendArgument(
        sb: StringBuilder,
        value: Any?,
        seen: IdentityHashMap<Any, Boolean>,
    ) {
        when (value) {
            null -> sb.append("null")
            is BooleanArray -> appendPrimitiveArray(sb, value, value.size) { a, i -> a[i] }
            is ByteArray -> appendPrimitiveArray(sb, value, value.size) { a, i -> a[i] }
            is CharArray -> appendPrimitiveArray(sb, value, value.size) { a, i -> a[i] }
            is ShortArray -> appendPrimitiveArray(sb, value, value.size) { a, i -> a[i] }
            is IntArray -> appendPrimitiveArray(sb, value, value.size) { a, i -> a[i] }
            is LongArray -> appendPrimitiveArray(sb, value, value.size) { a, i -> a[i] }
            is FloatArray -> appendPrimitiveArray(sb, value, value.size) { a, i -> a[i] }
            is DoubleArray -> appendPrimitiveArray(sb, value, value.size) { a, i -> a[i] }
            is Array<*> -> appendObjectArray(sb, value, seen)
            else -> appendToString(sb, value)
        }
    }

    private inline fun <T> appendPrimitiveArray(
        sb: StringBuilder,
        array: T,
        size: Int,
        element: (T, Int) -> Any,
    ) {
        sb.append('[')
        for (i in 0 until size) {
            if (i > 0) sb.append(", ")
            sb.append(element(array, i))
        }
        sb.append(']')
    }

    private fun appendObjectArray(
        sb: StringBuilder,
        array: Array<*>,
        seen: IdentityHashMap<Any, Boolean>,
    ) {
        sb.append('[')
        if (seen.containsKey(array)) {
            sb.append("...")
        } else {
            seen[array] = true
            for (i in array.indices) {
                if (i > 0) sb.append(", ")
                appendArgument(sb, array[i], seen)
            }
            seen.remove(array)
        }
        sb.append(']')
    }

    private fun appendToString(sb: StringBuilder, value: Any) {
        val text = try {
            value.toString()
        } catch (_: Throwable) {
            "[FAILED toString()]"
        }
        sb.append(text)
    }
}
