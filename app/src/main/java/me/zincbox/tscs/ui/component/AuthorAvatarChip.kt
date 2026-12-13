package me.zincbox.tscs.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.absoluteValue

/**
 * Avatar chip with auto-derived initials, hash-based background color, and two-line text.
 *
 * Follows Fluent UI React's PersonaCoin pattern for initial extraction and color derivation.
 */
@Composable
fun AuthorAvatarChip(
    name: String,
    role: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val initials = remember(name) { deriveInitials(name) }
    val bgColor = remember(name) { AVATAR_PALETTE[avatarColorIndex(name)] }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.then(
            if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        ),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(bgColor),
        ) {
            Text(
                text = initials,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                text = name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = role,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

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
