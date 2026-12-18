package me.zincbox.tscs.ui.component

import androidx.compose.ui.graphics.Color
import kotlin.math.absoluteValue

/** Derive 1-2 initials from a display name (supports CJK and Latin). */
internal fun deriveInitials(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "?"
    val firstChar = trimmed.first()
    // CJK characters: use first 1 character (CJK names don't split on spaces for initials)
    if (firstChar.code in 0x4E00..0x9FFF || firstChar.code in 0x3400..0x4DBF) {
        return firstChar.toString()
    }
    val parts = trimmed.split("\\s+".toRegex()).filter { it.isNotEmpty() }
    return when {
        parts.size >= 2 -> "${parts.first().first().uppercaseChar()}${parts.last().first().uppercaseChar()}"
        parts.size == 1 -> parts.first().first().uppercaseChar().toString()
        else -> "?"
    }
}

/** Fluent-UI-style hash: XOR-rotate over the string chars. */
internal fun avatarColorIndex(name: String): Int {
    var hash = 0
    for (i in name.indices.reversed()) {
        val ch = name[i].code
        val shift = i % 8
        hash = hash xor ((ch shl shift) + (ch shr (8 - shift)))
    }
    return hash.absoluteValue % AVATAR_PALETTE.size
}

/** Material 3-compatible muted palette (12 colors). */
internal val AVATAR_PALETTE = listOf(
    Color(0xFFE57373), // Red 300
    Color(0xFFF06292), // Pink 300
    Color(0xFFBA68C8), // Purple 300
    Color(0xFF9575CD), // Deep Purple 300
    Color(0xFF7986CB), // Indigo 300
    Color(0xFF64B5F6), // Blue 300
    Color(0xFF4FC3F7), // Light Blue 300
    Color(0xFF4DD0E1), // Cyan 300
    Color(0xFF4DB6AC), // Teal 300
    Color(0xFF81C784), // Green 300
    Color(0xFFFFB74D), // Orange 300
    Color(0xFFA1887F), // Brown 300
)
