package me.zincbox.tscs.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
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
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            AsyncImage(
                model = pack.catalog.thumbnail,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(120.dp)
                    .height(68.dp)
                    .clip(MaterialTheme.shapes.small),
            )

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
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

                // Badges + version + UGC stats in one row
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxWidth(),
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
                    if (pack.ugcPop != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        ) {
                            Icon(
                                Icons.Filled.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${pack.ugcPop.view}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 2.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Filled.Download,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${pack.ugcPop.download}",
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

internal fun PlatformLocalState.toBadgeStatus(): BadgeStatus = when {
    downloadTask != null && downloadTask.status in setOf(
        DownloadStatus.PENDING, DownloadStatus.RUNNING, DownloadStatus.VERIFYING
    ) -> BadgeStatus.DOWNLOADING
    hasUpdate -> BadgeStatus.HAS_UPDATE
    installedVersion != null -> BadgeStatus.INSTALLED_LATEST
    else -> BadgeStatus.NOT_INSTALLED
}
