package me.zincbox.tscs.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import me.zincbox.tscs.ui.theme.LocalHqImageLoader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.domain.model.PlatformLocalState
import me.zincbox.tscs.domain.model.RichPack

/**
 * Compact card for a package in Explore / Library lists.
 * Displays thumbnail, name, author, platform badges, and UGC stats.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PackCard(
    pack: RichPack,
    effectivePlatform: GamePlatform?,
    preferEnglish: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = if (preferEnglish && pack.catalog.nameEn.isNotBlank())
        pack.catalog.nameEn else pack.catalog.nameLo
    val author = pack.uploader?.let {
        if (preferEnglish && it.nameEn.isNotBlank()) it.nameEn else it.nameLo
    } ?: pack.catalog.uploader

    ElevatedCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(packCardHeight()),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val lqUrl = pack.catalog.thumbnailLq.ifBlank { null }
            val fullUrl = pack.catalog.thumbnail.ifBlank { null }
            val hasLq = lqUrl != null
            val hqImageLoader = LocalHqImageLoader.current
            val platformContext = LocalPlatformContext.current
            val imageLoader = if (hasLq) {
                SingletonImageLoader.get(platformContext)
            } else {
                hqImageLoader
            }
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(if (hasLq) lqUrl else fullUrl)
                    .placeholderMemoryCacheKey(fullUrl)
                    .crossfade(true)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = name,
                imageLoader = imageLoader,
                placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceContainerHighest),
                error = ColorPainter(MaterialTheme.colorScheme.surfaceContainerHighest),
                fallback = ColorPainter(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .aspectRatio(4f / 3f),
            )

            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleSmall,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = author,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(Modifier.height(4.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    // Badges + version on the left
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .wrapContentWidth(unbounded = true, align = Alignment.Start),
                    ) {
                        for ((platform, pState) in pack.platformStates) {
                            PlatformBadge(
                                platform = platform,
                                status = pState.toBadgeStatus(),
                                isEffective = platform == effectivePlatform,
                            )
                        }
                        val latestVersion = pack.platformStates.values
                            .firstOrNull()?.latestRemoteVersion
                        if (latestVersion != null) {
                            Text(
                                text = "v$latestVersion",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterVertically),
                            )
                        }
                    }
                    // Download count right-aligned
                    val dlCount = pack.ugcPop?.download ?: 0
                    val dateStr = if (pack.catalog.timestamp > 0) {
                        SimpleDateFormat("yy-MM-dd", Locale.ROOT)
                            .format(Date(pack.catalog.timestamp * 1000))
                    } else null
                    if (dateStr != null) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = dateStr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 2.dp),
                        )
                    }
                    if (dlCount > 0) {
                        Spacer(Modifier.width(4.dp))
                        Box(
                            modifier = Modifier.widthIn(min = 46.dp),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = formatCompactCount(dlCount),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun formatCompactCount(count: Int): String = when {
    count >= 1000 -> "%.1fk".format(count / 1000.0)
    else -> "$count"
}

internal fun PlatformLocalState.toBadgeStatus(): BadgeStatus = when {
    downloadTask != null && downloadTask.status in setOf(
        DownloadStatus.PENDING, DownloadStatus.RUNNING, DownloadStatus.VERIFYING
    ) -> BadgeStatus.DOWNLOADING
    hasUpdate -> BadgeStatus.HAS_UPDATE
    installedVersion != null -> BadgeStatus.INSTALLED_LATEST
    else -> BadgeStatus.NOT_INSTALLED
}

@Composable
internal fun packCardHeight(anyDownloading: Boolean = false): Dp {
    val density = LocalDensity.current
    val typography = MaterialTheme.typography

    return with(density) {
        val titleLine = typography.titleSmall.lineHeight.toDp()
        val bodyLine = typography.bodySmall.lineHeight.toDp()
        val labelLine = typography.labelSmall.lineHeight.toDp()

        val badgeContent = if (anyDownloading) {
            maxOf(labelLine, 10.dp)
        } else {
            labelLine
        }
        val badgeH = badgeContent + 4.dp
        val bottomH = maxOf(badgeH, bodyLine, 12.dp)

        // 8 top + title*2 + body + 4 spacer + bottom + 8 bottom
        20.dp + titleLine * 2 + bodyLine + bottomH
    }
}
