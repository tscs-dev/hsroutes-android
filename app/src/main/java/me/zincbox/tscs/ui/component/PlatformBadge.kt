package me.zincbox.tscs.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform

enum class BadgeStatus {
    NOT_INSTALLED,
    INSTALLED_LATEST,
    HAS_UPDATE,
    DOWNLOADING,
    DELISTED,
}

/**
 * Compact platform badge ("H2" / "HL") with status indicator.
 *
 * @param platform The game platform to display.
 * @param status Local installation / download status.
 * @param isEffective True if this platform matches the device's current game.
 */
@Composable
fun PlatformBadge(
    platform: GamePlatform,
    modifier: Modifier = Modifier,
    status: BadgeStatus = BadgeStatus.NOT_INSTALLED,
    isEffective: Boolean = false,
) {
    val shape = RoundedCornerShape(6.dp)
    val colors = MaterialTheme.colorScheme

    val (bgColor, textColor, suffix) = when (status) {
        BadgeStatus.DOWNLOADING -> Triple(
            if (isEffective) colors.primaryContainer else colors.surfaceVariant,
            if (isEffective) colors.onPrimaryContainer else colors.onSurfaceVariant,
            null,
        )
        BadgeStatus.HAS_UPDATE -> Triple(
            if (isEffective) colors.tertiary else colors.tertiaryContainer,
            if (isEffective) colors.onTertiary else colors.onTertiaryContainer,
            Icons.Default.ArrowUpward,
        )
        BadgeStatus.INSTALLED_LATEST -> Triple(
            if (isEffective) colors.primary else colors.primaryContainer,
            if (isEffective) colors.onPrimary else colors.onPrimaryContainer,
//            Icons.Default.CheckCircleOutline,
            null, // This seems to look better
        )
        BadgeStatus.DELISTED -> Triple(
            colors.errorContainer.copy(alpha = 0.55f),
            colors.error,
            null,
        )
        else -> Triple(Color.Transparent, colors.onSurfaceVariant, null)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .clip(shape)
            .then(
                if (status == BadgeStatus.NOT_INSTALLED) {
                    Modifier.border(1.dp, colors.outline, shape)
                } else {
                    Modifier.background(bgColor, shape)
                }
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = platform.badge,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (status == BadgeStatus.NOT_INSTALLED) colors.onSurfaceVariant else textColor,
        )
        if (status == BadgeStatus.DELISTED) {
            Text(
                text = stringResource(R.string.library_badge_delisted),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = textColor,
                maxLines = 1,
            )
        }
        if (suffix != null) {
            Icon(suffix, status.name,
                    modifier = Modifier.size(10.dp))
        }
        if (status == BadgeStatus.DOWNLOADING) {
            CircularProgressIndicator(
                modifier = Modifier.size(10.dp),
                strokeWidth = 1.5.dp,
                color = textColor,
            )
        }
    }
}
