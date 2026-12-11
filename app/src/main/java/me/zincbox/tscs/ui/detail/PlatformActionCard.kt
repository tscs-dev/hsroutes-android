package me.zincbox.tscs.ui.detail

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.ui.component.PlatformBadge
import me.zincbox.tscs.ui.component.BadgeStatus

/**
 * Operation card for a single platform within the pack detail pane.
 * Shows install state, download/update/uninstall actions, and version picker.
 */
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
        GamePlatform.HMMSIM -> "H2 · Hmmsim 2"
        GamePlatform.HMMSIM_LEGACY -> "HL · Hmmsim Legacy"
    }

    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                val badgeStatus = when {
                    state.downloadTask?.status in setOf(DownloadStatus.PENDING, DownloadStatus.RUNNING, DownloadStatus.VERIFYING) -> BadgeStatus.DOWNLOADING
                    state.hasUpdate -> BadgeStatus.HAS_UPDATE
                    state.installedVersion != null -> BadgeStatus.INSTALLED_LATEST
                    else -> BadgeStatus.NOT_INSTALLED
                }
                PlatformBadge(platform = platform, status = badgeStatus, isEffective = isEffective)
                Spacer(Modifier.width(8.dp))
                Text(platformName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (isEffective) {
                    AssistChip(onClick = {}, label = { Text("当前游戏", style = MaterialTheme.typography.labelSmall) })
                }
            }

            Spacer(Modifier.height(4.dp))

            // Version + size
            if (state.latestFile != null) {
                Text(
                    "最新 v${state.latestFile.version} · ${state.latestFile.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Local state
            val localText = when {
                state.hasUpdate -> "可更新至 v${state.latestFile?.version}"
                state.installedVersion != null && platform == GamePlatform.HMMSIM_LEGACY ->
                    "已下载至 HSRoutesDownload v${state.installedVersion}"
                state.installedVersion != null -> "已安装 v${state.installedVersion}"
                else -> "未安装"
            }
            val localColor = when {
                state.hasUpdate -> MaterialTheme.colorScheme.tertiary
                state.installedVersion != null -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(localText, style = MaterialTheme.typography.bodySmall, color = localColor)

            if (platform == GamePlatform.HMMSIM_LEGACY && state.installedVersion != null) {
                Text(
                    "需在游戏内选择导入",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(8.dp))

            // Active download progress
            val task = state.downloadTask
            if (task != null && task.status in setOf(DownloadStatus.PENDING, DownloadStatus.RUNNING, DownloadStatus.VERIFYING)) {
                LinearProgressIndicator(
                    progress = { task.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when (task.status) {
                            DownloadStatus.VERIFYING -> "校验中..."
                            DownloadStatus.PENDING -> "排队中..."
                            else -> formatSpeed(task.speedBytesPerSec)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Default.Cancel, contentDescription = "取消")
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
                            Button(onClick = onUpdate) { Text("更新") }
                            OutlinedButton(onClick = onUninstall) { Text("卸载") }
                        }
                        state.installedVersion != null -> {
                            OutlinedButton(onClick = onUninstall) {
                                Text(if (platform == GamePlatform.HMMSIM_LEGACY) "删除文件" else "卸载")
                            }
                            if (state.canSwitchTrain && !disallowSwitchTrain) {
                                FilledTonalButton(onClick = {
                                    Toast.makeText(context, "换车工坊将在下一版本实现", Toast.LENGTH_SHORT).show()
                                }) { Text("换车") }
                            }
                        }
                        state.latestFile != null -> {
                            Button(onClick = onDownload) {
                                Text("下载 ${state.latestFile.size}")
                            }
                        }
                    }
                }
            }

            // History versions button
            if (state.allFiles.size > 1) {
                TextButton(onClick = onVersionPicker) {
                    Text("历史版本 (${state.allFiles.size})")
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
