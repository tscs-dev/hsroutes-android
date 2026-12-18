package me.zincbox.tscs.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.R
import me.zincbox.tscs.core.storage.ParsedLocalFile
import me.zincbox.tscs.domain.model.DelistedPackInfo
import me.zincbox.tscs.ui.component.BadgeStatus
import me.zincbox.tscs.ui.component.PlatformBadge
import me.zincbox.tscs.ui.component.formatBytes

/**
 * Unified wrapper so delisted packs, orphaned switched routes, and unmanaged external files
 * can be sorted and displayed together cleanly under the "Other local files" section.
 */
sealed interface OtherLocalItem {
    val key: String
    val sortName: String
    val sizeBytes: Long
    val lastModifiedMillis: Long

    data class Delisted(val info: DelistedPackInfo) : OtherLocalItem {
        override val key: String get() = "d_${info.packId}_${info.platform}"
        override val sortName: String get() = info.packId
        override val sizeBytes: Long get() = info.sizeBytes
        override val lastModifiedMillis: Long get() = info.lastModifiedMillis
    }

    data class Orphaned(val route: ParsedLocalFile.SwitchedRoute) : OtherLocalItem {
        override val key: String get() = "o_${route.file.absolutePath}"
        override val sortName: String get() = route.trainSummary
        override val sizeBytes: Long get() = route.sizeBytes
        override val lastModifiedMillis: Long get() = route.lastModifiedMillis
    }

    data class Unmanaged(val file: ParsedLocalFile.UnmanagedExternal) : OtherLocalItem {
        override val key: String get() = "u_${file.file.absolutePath}"
        override val sortName: String get() = file.displayName
        override val sizeBytes: Long get() = file.sizeBytes
        override val lastModifiedMillis: Long get() = file.lastModifiedMillis
    }
}

@Composable
fun DelistedPackCard(
    info: DelistedPackInfo,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val metaStyle = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")

    LocalFileCardShell(
        onDelete = onDelete,
        modifier = modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlatformBadge(platform = info.platform, status = BadgeStatus.INSTALLED_LATEST)
            Spacer(Modifier.width(8.dp))
            Text(
                text = info.packId,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(5.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(text = "v${info.version}", style = metaStyle, color = colors.onSurfaceVariant)
            if (info.sizeBytes > 0L) {
                Text(text = formatBytes(info.sizeBytes), style = metaStyle, color = colors.onSurfaceVariant)
            }
            InlineTypeTag(
                text = stringResource(R.string.library_badge_delisted),
                containerColor = colors.errorContainer.copy(alpha = 0.55f),
                contentColor = colors.error,
            )
        }
    }
}

@Composable
fun OrphanedSwitchedCard(
    route: ParsedLocalFile.SwitchedRoute,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val metaStyle = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")

    LocalFileCardShell(
        onDelete = onDelete,
        modifier = modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlatformBadge(platform = route.platform, status = BadgeStatus.INSTALLED_LATEST)
            Spacer(Modifier.width(8.dp))
            Text(
                text = route.parentPackId,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(5.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (route.sizeBytes > 0L) {
                Text(text = formatBytes(route.sizeBytes), style = metaStyle, color = colors.onSurfaceVariant)
            }
            Text(
                text = stringResource(R.string.library_label_switched_route, route.trainSummary),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun UnmanagedFileCard(
    file: ParsedLocalFile.UnmanagedExternal,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val metaStyle = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")

    LocalFileCardShell(
        onDelete = onDelete,
        modifier = modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlatformBadge(platform = file.platform, status = BadgeStatus.NOT_INSTALLED)
            Spacer(Modifier.width(8.dp))
            Text(
                text = file.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(5.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(text = formatBytes(file.sizeBytes), style = metaStyle, color = colors.onSurfaceVariant)
            InlineTypeTag(
                text = stringResource(R.string.library_badge_external),
                containerColor = colors.surfaceContainerHigh,
                contentColor = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LocalFileCardShell(
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.75f)),
        colors = CardDefaults.outlinedCardColors(containerColor = colors.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                content()
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.common_cd_delete),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun InlineTypeTag(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Box(
        modifier = Modifier
            .background(containerColor, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
        )
    }
}
