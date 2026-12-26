package me.zincbox.tscs.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.chooseBilingual
import me.zincbox.tscs.core.storage.ParsedLocalFile
import me.zincbox.tscs.domain.model.PlatformLocalState
import me.zincbox.tscs.domain.model.RichPack
import me.zincbox.tscs.ui.component.BadgeStatus
import me.zincbox.tscs.ui.component.PlatformBadge
import me.zincbox.tscs.ui.component.formatBytes

/**
 * Compact file-management card for an installed catalog pack.
 *
 * - Tapping the card opens pack details (no redundant "Update" button stealing width).
 * - Update status is surfaced cleanly via PlatformBadge(↑) + "vOld → vNew" in tertiary accent.
 * - Displays local disk footprint and attached switched-train variants grouped per platform.
 * - Platforms with only switched routes (no base files) are shown with a red "not installed" label.
 */
@Composable
fun InstalledPackCard(
    pack: RichPack,
    preferEnglish: Boolean,
    effectivePlatform: GamePlatform?,
    onClick: () -> Unit,
    onUninstall: (String, GamePlatform) -> Unit,
    modifier: Modifier = Modifier,
    onDeleteSwitched: (ParsedLocalFile.SwitchedRoute) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val dividerColor = colors.outlineVariant.copy(alpha = 0.6f)

    val name = chooseBilingual(pack.catalog.nameLo, pack.catalog.nameEn, preferEnglish)

    val platformsToShow = pack.platformStates.filter { (_, ps) ->
        ps.localFiles.isNotEmpty() || ps.switchedRoutes.isNotEmpty()
    }

    val cardBorder = if (pack.hasAnyUpdate) {
        BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.45f))
    } else {
        BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.8f))
    }

    OutlinedCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        border = cardBorder,
        colors = CardDefaults.outlinedCardColors(containerColor = colors.surface),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            when (platformsToShow.size) {
                0 -> {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    )
                }

                1 -> {
                    val (platform, pState) = platformsToShow.entries.first()
                    val hasBaseFiles = pState.localFiles.isNotEmpty()
                    val badgeStatus = when {
                        pState.isDelisted -> BadgeStatus.DELISTED
                        pState.hasUpdate -> BadgeStatus.HAS_UPDATE
                        hasBaseFiles -> BadgeStatus.INSTALLED_LATEST
                        else -> BadgeStatus.NOT_INSTALLED
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 14.dp,
                                end = if (hasBaseFiles) 4.dp else 14.dp,
                                top = 10.dp,
                                bottom = 10.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PlatformBadge(
                                    platform = platform,
                                    status = badgeStatus,
                                    isEffective = platform == effectivePlatform,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(5.dp))
                            PlatformMetaRow(platform = platform, pState = pState)
                        }

                        if (hasBaseFiles) {
                            IconButton(onClick = { onUninstall(pack.catalog.identifier, platform) }) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = stringResource(
                                        if (platform == GamePlatform.HMMSIM_LEGACY) R.string.common_cd_delete else R.string.common_cd_uninstall,
                                    ),
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    if (pState.switchedRoutes.isNotEmpty()) {
                        SwitchedRoutesBlock(
                            routes = pState.switchedRoutes,
                            onDeleteSwitched = onDeleteSwitched,
                        )
                    }
                }

                else -> {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                    for ((platform, pState) in platformsToShow) {
                        val hasBaseFiles = pState.localFiles.isNotEmpty()
                        val badgeStatus = when {
                            pState.isDelisted -> BadgeStatus.DELISTED
                            pState.hasUpdate -> BadgeStatus.HAS_UPDATE
                            hasBaseFiles -> BadgeStatus.INSTALLED_LATEST
                            else -> BadgeStatus.NOT_INSTALLED
                        }
                        HorizontalDivider(thickness = 1.dp, color = dividerColor)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = 14.dp,
                                    end = if (hasBaseFiles) 4.dp else 14.dp,
                                    top = 8.dp,
                                    bottom = 8.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlatformBadge(
                                platform = platform,
                                status = badgeStatus,
                                isEffective = platform == effectivePlatform,
                            )
                            Spacer(Modifier.width(10.dp))
                            PlatformMetaRow(
                                platform = platform,
                                pState = pState,
                                modifier = Modifier.weight(1f),
                            )
                            if (hasBaseFiles) {
                                IconButton(onClick = { onUninstall(pack.catalog.identifier, platform) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = stringResource(
                                            if (platform == GamePlatform.HMMSIM_LEGACY) R.string.common_cd_delete else R.string.common_cd_uninstall,
                                        ),
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                        if (pState.switchedRoutes.isNotEmpty()) {
                            SwitchedRoutesBlock(
                                routes = pState.switchedRoutes,
                                onDeleteSwitched = onDeleteSwitched,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Switched-route sub-rows with surfaceContainerLow background and click-consuming wrapper. */
@Composable
private fun SwitchedRoutesBlock(
    routes: List<ParsedLocalFile.SwitchedRoute>,
    onDeleteSwitched: (ParsedLocalFile.SwitchedRoute) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceContainerLow)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            ) { /* consume click so child rows don't open parent detail */ }
            .padding(vertical = 4.dp),
    ) {
        for (sr in routes) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Train,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = sr.trainSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = formatBytes(sr.sizeBytes),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onDeleteSwitched(sr) }) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.common_cd_delete),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlatformMetaRow(
    platform: GamePlatform,
    pState: PlatformLocalState,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val localBytes = pState.localFiles.sumOf { it.sizeBytes }
    val versionStyle = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                pState.hasUpdate && pState.installedVersion != null -> {
                    val target = pState.latestRemoteVersion?.takeIf { it.isNotBlank() }?.let { "v$it" } ?: ""
                    Text(
                        text = if (target.isNotEmpty()) "v${pState.installedVersion} → $target" else "v${pState.installedVersion}",
                        style = versionStyle,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.tertiary,
                        maxLines = 1,
                    )
                }

                pState.installedVersion != null -> {
                    Text(
                        text = "v${pState.installedVersion}",
                        style = versionStyle,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }

                else -> {
                    Text(
                        text = stringResource(R.string.common_status_not_installed),
                        style = versionStyle,
                        color = if (pState.switchedRoutes.isNotEmpty()) colors.error else colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            if (localBytes > 0L) {
                Text(
                    text = formatBytes(localBytes),
                    style = versionStyle,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            if (platform == GamePlatform.HMMSIM_LEGACY && pState.installedVersion != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = stringResource(R.string.library_badge_needs_import),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
