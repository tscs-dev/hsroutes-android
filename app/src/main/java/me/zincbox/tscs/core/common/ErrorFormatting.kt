package me.zincbox.tscs.core.common

/**
 * Formats a [Throwable] into a compact, user-readable multi-line string
 * suitable for on-screen display (e.g. Splash checklist, download failure cards).
 *
 * Recursively expands [Throwable.cause] and [Throwable.suppressed] chains,
 * printing only class names and messages — **no stack traces**.
 *
 * This follows Java's `addSuppressed` convention: when multiple operations
 * are tried and all fail, the primary exception carries each individual
 * failure via `addSuppressed()`.
 */
fun Throwable.toUserFriendlyString(maxDepth: Int = 4): String {
    val sb = StringBuilder()
    appendThrowable(sb, this, depth = 0, maxDepth = maxDepth)
    return sb.toString().trimEnd()
}

private fun appendThrowable(
    sb: StringBuilder,
    t: Throwable,
    depth: Int,
    maxDepth: Int,
) {
    if (depth > maxDepth) {
        sb.appendLine("${"  ".repeat(depth)}...")
        return
    }
    val indent = "  ".repeat(depth)
    sb.appendLine("$indent${t.javaClass.simpleName}: ${t.message ?: "(no message)"}")

    t.cause?.let { cause ->
        sb.appendLine("${indent}Caused by: ")
        appendThrowable(sb, cause, depth + 1, maxDepth)
    }
    for (sup in t.suppressed) {
        sb.appendLine("${indent}Related to: ")
        appendThrowable(sb, sup, depth + 1, maxDepth)
    }
}
