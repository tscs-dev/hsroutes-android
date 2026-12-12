package me.zincbox.tscs.ui.detail

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.ui.component.PlatformBadge
import me.zincbox.tscs.ui.component.BadgeStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlatformActionCard(
    platform: GamePlatform,
    state: DetailPlatformState,
    isEffective: Boolean,
    disallowSwitchTrain: Boolean,
    onDownload: () -> Unit,
    onUpdate: () -> Unit,
    onUninstall: () -> Unit,
    onCancel: () -> Unit,
    onVersionPicker: () -> Unit,
    onSwitchTrain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val platformName = when (platform) {
        GamePlatform.HMMSIM -> "Hmmsim 2"
        GamePlatform.HMMSIM_LEGACY -> "Hmmsim Legacy"
    }

    val task = state.downloadTask
    val isActive = task != null && task.status in setOf(
        DownloadStatus.PENDING, DownloadStatus.RUNNING, DownloadStatus.VERIFYING,
    )
    val isFailed = task != null && task.status == DownloadStatus.FAILED

    val accentColor = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error
    val border = when {
        isFailed -> BorderStroke(2.dp, errorColor.copy(alpha = 0.5f))
        isActive -> BorderStroke(2.dp, accentColor)
        else -> null
    }

    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        border = border ?: CardDefaults.outlinedCardBorder(),
    ) {
        Column {
            // Top-edge progress bar when downloading
            if (isActive) {
                if (task.status == DownloadStatus.RUNNING && task.totalBytes > 0) {
                    LinearProgressIndicator(
                        progress = { task.progress },
                        drawStopIndicator = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(12.dp),
                        color = accentColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(12.dp),
                        color = accentColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                }
            }

            Column(modifier = Modifier.padding(16.dp)) {
                // Header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val badgeStatus = when {
                        isActive -> BadgeStatus.DOWNLOADING
                        state.hasUpdate -> BadgeStatus.HAS_UPDATE
                        state.installedVersion != null -> BadgeStatus.INSTALLED_LATEST
                        else -> BadgeStatus.NOT_INSTALLED
                    }
                    PlatformBadge(platform = platform, status = badgeStatus, isEffective = isEffective)
                    Spacer(Modifier.width(8.dp))
                    Text(platformName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    if (isEffective) {
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    stringResource(R.string.chip_current_game),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            },
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                // Version + size
                if (state.latestFile != null) {
                    Text(
                        stringResource(R.string.detail_latest_version, state.latestFile.version, state.latestFile.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Local state
                val localText = when {
                    state.hasUpdate -> stringResource(R.string.detail_has_update, state.latestFile?.version ?: "")
                    state.installedVersion != null && platform == GamePlatform.HMMSIM_LEGACY ->
                        stringResource(R.string.detail_downloaded_hl, state.installedVersion)
                    state.installedVersion != null -> stringResource(R.string.detail_installed, state.installedVersion)
                    else -> stringResource(R.string.detail_not_installed)
                }
                val localColor = when {
                    state.hasUpdate -> MaterialTheme.colorScheme.tertiary
                    state.installedVersion != null -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(localText, style = MaterialTheme.typography.bodySmall, color = localColor)

                if (platform == GamePlatform.HMMSIM_LEGACY && state.installedVersion != null) {
                    Text(
                        stringResource(R.string.detail_hl_needs_import),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(8.dp))

                // Active download status text + cancel
                if (isActive) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val statusText = when (task!!.status) {
                            DownloadStatus.VERIFYING -> stringResource(R.string.detail_verifying)
                            DownloadStatus.PENDING -> stringResource(R.string.detail_pending)
                            else -> {
                                val speedStr = formatSpeed(task.speedBytesPerSec)
                                val sizeStr = if (task.totalBytes > 0) {
                                    "${formatBytes(task.downloadedBytes)} / ${formatBytes(task.totalBytes)}"
                                } else {
                                    formatBytes(task.downloadedBytes)
                                }
                                "$sizeStr · $speedStr"
                            }
                        }
                        Text(
                            statusText,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Default.Cancel, contentDescription = stringResource(R.string.cd_cancel))
                        }
                    }
                } else if (isFailed) {
                    // Failed download: status header + full-width error detail + dismiss button
                    Text(
                        text = stringResource(R.string.download_status_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = errorColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (!task!!.errorMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surfaceContainerHighest,
                                    RoundedCornerShape(6.dp),
                                )
                                .padding(8.dp),
                        ) {
                            SelectionContainer {
                                Text(
                                    text = task.errorMessage,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = onCancel) {
                            Text(stringResource(R.string.btn_cancel), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else {
                    // Action buttons
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        when {
                            state.hasUpdate -> {
                                Button(onClick = onUpdate) { Text(stringResource(R.string.btn_update)) }
                                OutlinedButton(onClick = onUninstall) { Text(stringResource(R.string.btn_uninstall)) }
                            }
                            state.installedVersion != null -> {
                                OutlinedButton(onClick = onUninstall) {
                                    Text(
                                        if (platform == GamePlatform.HMMSIM_LEGACY)
                                            stringResource(R.string.btn_delete_file)
                                        else
                                            stringResource(R.string.btn_uninstall),
                                    )
                                }
                                if (state.canSwitchTrain && !disallowSwitchTrain) {
                                    FilledTonalButton(onClick = {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.toast_workshop_next_version),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }) { Text(stringResource(R.string.btn_switch_train)) }
                                }
                            }
                            state.latestFile != null -> {
                                Button(onClick = onDownload) {
                                    Text(stringResource(R.string.btn_download, state.latestFile.size))
                                }
                            }
                        }

                        // History versions button
                        if (state.allFiles.size > 1) {
                            TextButton(onClick = onVersionPicker) {
                                Text(stringResource(R.string.btn_history_versions, state.allFiles.size))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatSpeed(bps: Long): String = when {
    bps >= 1_048_576 -> "%.1f MB/s".format(bps / 1_048_576.0)
    bps >= 1024 -> "%.0f KB/s".format(bps / 1024.0)
    else -> "$bps B/s"
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
}
