package me.zincbox.tscs.ui.library

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.domain.model.DelistedPackInfo
import me.zincbox.tscs.domain.model.DownloadTaskState
import me.zincbox.tscs.domain.model.RichPack
import me.zincbox.tscs.ui.component.LegacyAppBanner
import me.zincbox.tscs.ui.component.PlatformBadge
import me.zincbox.tscs.ui.component.BadgeStatus
import me.zincbox.tscs.core.storage.ParsedLocalFile
import java.io.File

@Composable
fun LibraryScreen(
    onPackClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var deleteTarget by remember { mutableStateOf<DeleteTarget?>(null) }

    // Delete confirmation dialog
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("确认删除") },
            text = { Text(target.message) },
            confirmButton = {
                TextButton(onClick = {
                    target.onConfirm()
                    deleteTarget = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            },
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        // Top actions
        item(key = "actions") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = {
                    Toast.makeText(context, "ZIP 导入将在下一版本实现", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(4.dp))
                    Text("导入 ZIP")
                }
                FilledTonalButton(onClick = {
                    Toast.makeText(context, "换车工坊将在下一版本实现", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Default.Build, null)
                    Spacer(Modifier.width(4.dp))
                    Text("换车工坊")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { viewModel.refreshInventory() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "刷新")
                }
            }
        }

        // Legacy app banner
        if (state.hasLegacyApp) {
            item(key = "legacy") { LegacyAppBanner() }
        }

        // Update banner
        if (state.totalUpdatable > 0) {
            item(key = "update_banner") {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Icon(
                            Icons.Default.SystemUpdateAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "发现 ${state.totalUpdatable} 个更新",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(onClick = {
                            Toast.makeText(context, "全部更新功能开发中", Toast.LENGTH_SHORT).show()
                        }) { Text("全部更新") }
                    }
                }
            }
        }

        // Platform filter
        item(key = "platform_filter") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                FilterChip(
                    selected = state.platformFilter == null,
                    onClick = { viewModel.setPlatformFilter(null) },
                    label = { Text("全部") },
                )
                FilterChip(
                    selected = state.platformFilter == GamePlatform.HMMSIM,
                    onClick = { viewModel.setPlatformFilter(
                        if (state.platformFilter == GamePlatform.HMMSIM) null else GamePlatform.HMMSIM
                    ) },
                    label = { Text("H2") },
                )
                FilterChip(
                    selected = state.platformFilter == GamePlatform.HMMSIM_LEGACY,
                    onClick = { viewModel.setPlatformFilter(
                        if (state.platformFilter == GamePlatform.HMMSIM_LEGACY) null else GamePlatform.HMMSIM_LEGACY
                    ) },
                    label = { Text("HL") },
                )
            }
        }

        // Active downloads
        if (state.activeTasks.isNotEmpty()) {
            item(key = "dl_header") { SectionHeader("下载队列") }
            items(state.activeTasks, key = { "${it.packId}_${it.platform}" }) { task ->
                DownloadTaskRow(task = task, viewModel = viewModel)
            }
        }

        // Installed packs (matched to remote)
        if (state.matchedPacks.isNotEmpty()) {
            item(key = "installed_header") { SectionHeader("已安装") }
            items(state.matchedPacks, key = { it.catalog.identifier }) { pack ->
                InstalledPackCard(
                    pack = pack,
                    preferEnglish = state.preferEnglish,
                    effectivePlatform = state.effectivePlatform,
                    onClick = { onPackClick(pack.catalog.identifier) },
                    onUninstall = { packId, platform ->
                        deleteTarget = DeleteTarget(
                            message = "确定卸载 ${pack.catalog.nameLo} ($platform) 吗？",
                            onConfirm = { viewModel.uninstallPack(packId, platform) },
                        )
                    },
                )
            }
        }

        // Delisted packs
        if (state.delistedPacks.isNotEmpty()) {
            item(key = "delisted_header") { SectionHeader("已下架 / 仅本地") }
            items(state.delistedPacks, key = { "${it.packId}_${it.platform}" }) { pack ->
                DelistedPackRow(
                    info = pack,
                    onDelete = {
                        deleteTarget = DeleteTarget(
                            message = "确定删除 ${pack.packId} (${pack.platform.badge}) v${pack.version} 吗？",
                            onConfirm = { viewModel.deleteFile(pack.file) },
                        )
                    },
                )
            }
        }

        // Orphaned train-switch packs
        if (state.orphanedSwitched.isNotEmpty()) {
            item(key = "orphan_header") { SectionHeader("本地换车包") }
            items(state.orphanedSwitched, key = { it.file.absolutePath }) { sr ->
                OrphanedSwitchedRow(
                    route = sr,
                    onDelete = {
                        deleteTarget = DeleteTarget(
                            message = "确定删除换车包 ${sr.trainSummary} 吗？",
                            onConfirm = { viewModel.deleteFile(sr.file) },
                        )
                    },
                )
            }
        }

        // Unmanaged files
        if (state.unmanagedFiles.isNotEmpty()) {
            item(key = "unmanaged_header") { SectionHeader("本地外部包") }
            items(state.unmanagedFiles, key = { it.file.absolutePath }) { uf ->
                UnmanagedFileRow(
                    file = uf,
                    onDelete = {
                        deleteTarget = DeleteTarget(
                            message = "确定删除 ${uf.displayName} 吗？",
                            onConfirm = { viewModel.deleteFile(uf.file) },
                        )
                    },
                )
            }
        }

        // Empty state
        if (state.matchedPacks.isEmpty() && state.delistedPacks.isEmpty() &&
            state.unmanagedFiles.isEmpty() && state.orphanedSwitched.isEmpty() &&
            state.activeTasks.isEmpty()
        ) {
            item(key = "empty") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "车库是空的",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "前往探索页下载线路包",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ── Sub-components ─────────────────────────────────────────────────

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun DownloadTaskRow(task: DownloadTaskState, viewModel: LibraryViewModel) {
    val name = task.titleLo.ifBlank { task.packId }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlatformBadge(
                    platform = task.platform,
                    status = BadgeStatus.DOWNLOADING,
                )
                Spacer(Modifier.width(8.dp))
                Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("v${task.targetVersion}", style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { task.progress },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(2.dp))
            Row {
                val statusText = when (task.status) {
                    DownloadStatus.PENDING -> "等待中"
                    DownloadStatus.RUNNING -> formatSpeed(task.speedBytesPerSec)
                    DownloadStatus.PAUSED -> "已暂停"
                    DownloadStatus.VERIFYING -> "校验中"
                    DownloadStatus.FAILED -> "失败: ${task.errorMessage ?: "未知错误"}"
                    else -> ""
                }
                Text(statusText, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { viewModel.cancelTask(task.packId, task.platform) }) {
                    Text("取消", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun InstalledPackCard(
    pack: RichPack,
    preferEnglish: Boolean,
    effectivePlatform: GamePlatform?,
    onClick: () -> Unit,
    onUninstall: (String, GamePlatform) -> Unit,
) {
    val name = if (preferEnglish && pack.catalog.nameEn.isNotBlank())
        pack.catalog.nameEn else pack.catalog.nameLo

    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            for ((platform, pState) in pack.platformStates) {
                if (pState.localFiles.isEmpty()) continue
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlatformBadge(
                        platform = platform,
                        status = if (pState.hasUpdate) BadgeStatus.HAS_UPDATE else BadgeStatus.INSTALLED_LATEST,
                        isEffective = platform == effectivePlatform,
                    )
                    Spacer(Modifier.width(8.dp))
                    val vText = "v${pState.installedVersion}"
                    Text(vText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    if (platform == GamePlatform.HMMSIM_LEGACY) {
                        Text(
                            "需在游戏内导入",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    IconButton(onClick = { onUninstall(pack.catalog.identifier, platform) }) {
                        Icon(Icons.Default.Delete, contentDescription = "卸载", modifier = androidx.compose.ui.Modifier.padding(0.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DelistedPackRow(info: DelistedPackInfo, onDelete: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            PlatformBadge(platform = info.platform, status = BadgeStatus.INSTALLED_LATEST)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(info.packId, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "v${info.version} · 远程已下架",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "删除")
            }
        }
    }
}

@Composable
private fun OrphanedSwitchedRow(route: ParsedLocalFile.SwitchedRoute, onDelete: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            PlatformBadge(platform = route.platform, status = BadgeStatus.INSTALLED_LATEST)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("→ 换车: ${route.trainSummary}", style = MaterialTheme.typography.bodySmall)
                Text(
                    "父线路: ${route.parentPackId}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "删除")
            }
        }
    }
}

@Composable
private fun UnmanagedFileRow(file: ParsedLocalFile.UnmanagedExternal, onDelete: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            PlatformBadge(platform = file.platform, status = BadgeStatus.NOT_INSTALLED)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(file.displayName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatSize(file.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "删除")
            }
        }
    }
}

private data class DeleteTarget(val message: String, val onConfirm: () -> Unit)

private fun formatSpeed(bps: Long): String = when {
    bps >= 1_048_576 -> "%.1f MB/s".format(bps / 1_048_576.0)
    bps >= 1024 -> "%.0f KB/s".format(bps / 1024.0)
    else -> "$bps B/s"
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> "%.1f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
