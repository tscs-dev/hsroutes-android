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
import androidx.compose.ui.res.stringResource
import me.zincbox.tscs.R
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
            title = { Text(stringResource(R.string.dialog_confirm_delete)) },
            text = { Text(target.message) },
            confirmButton = {
                TextButton(onClick = {
                    target.onConfirm()
                    deleteTarget = null
                }) { Text(stringResource(R.string.btn_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.btn_cancel)) }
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
                    Toast.makeText(context, context.getString(R.string.toast_zip_import_next_version), Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.btn_import_zip))
                }
                FilledTonalButton(onClick = {
                    Toast.makeText(context, context.getString(R.string.toast_workshop_next_version), Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Default.Build, null)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.btn_workshop))
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { viewModel.refreshInventory() }) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.cd_refresh))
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
                            stringResource(R.string.update_banner, state.totalUpdatable),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(onClick = {
                            Toast.makeText(context, context.getString(R.string.toast_batch_update_wip), Toast.LENGTH_SHORT).show()
                        }) { Text(stringResource(R.string.btn_update_all)) }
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
                    label = { Text(stringResource(R.string.filter_all)) },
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
            item(key = "dl_header") { SectionHeader(stringResource(R.string.section_download_queue)) }
            items(state.activeTasks, key = { "${it.packId}_${it.platform}" }) { task ->
                DownloadTaskRow(task = task, viewModel = viewModel)
            }
        }

        // Installed packs (matched to remote)
        if (state.matchedPacks.isNotEmpty()) {
            item(key = "installed_header") { SectionHeader(stringResource(R.string.section_installed)) }
            items(state.matchedPacks, key = { it.catalog.identifier }) { pack ->
                InstalledPackCard(
                    pack = pack,
                    preferEnglish = state.preferEnglish,
                    effectivePlatform = state.effectivePlatform,
                    onClick = { onPackClick(pack.catalog.identifier) },
                    onUninstall = { packId, platform ->
                        deleteTarget = DeleteTarget(
                            message = context.getString(R.string.confirm_uninstall_pack, pack.catalog.nameLo, platform),
                            onConfirm = { viewModel.uninstallPack(packId, platform) },
                        )
                    },
                )
            }
        }

        // Delisted packs
        if (state.delistedPacks.isNotEmpty()) {
            item(key = "delisted_header") { SectionHeader(stringResource(R.string.section_delisted)) }
            items(state.delistedPacks, key = { "${it.packId}_${it.platform}" }) { pack ->
                DelistedPackRow(
                    info = pack,
                    onDelete = {
                        deleteTarget = DeleteTarget(
                            message = context.getString(R.string.confirm_delete_pack, pack.packId, pack.platform.badge, pack.version),
                            onConfirm = { viewModel.deleteFile(pack.file) },
                        )
                    },
                )
            }
        }

        // Orphaned train-switch packs
        if (state.orphanedSwitched.isNotEmpty()) {
            item(key = "orphan_header") { SectionHeader(stringResource(R.string.section_orphan_switched)) }
            items(state.orphanedSwitched, key = { it.file.absolutePath }) { sr ->
                OrphanedSwitchedRow(
                    route = sr,
                    onDelete = {
                        deleteTarget = DeleteTarget(
                            message = context.getString(R.string.confirm_delete_switched, sr.trainSummary),
                            onConfirm = { viewModel.deleteFile(sr.file) },
                        )
                    },
                )
            }
        }

        // Unmanaged files
        if (state.unmanagedFiles.isNotEmpty()) {
            item(key = "unmanaged_header") { SectionHeader(stringResource(R.string.section_unmanaged)) }
            items(state.unmanagedFiles, key = { it.file.absolutePath }) { uf ->
                UnmanagedFileRow(
                    file = uf,
                    onDelete = {
                        deleteTarget = DeleteTarget(
                            message = context.getString(R.string.confirm_delete_file, uf.displayName),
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
                        stringResource(R.string.library_empty_title),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.library_empty_subtitle),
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
                Text("v${task.targetVersion}", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { task.progress },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(2.dp))
            Row {
                val statusText = when (task.status) {
                    DownloadStatus.PENDING -> stringResource(R.string.download_status_pending)
                    DownloadStatus.RUNNING -> formatSpeed(task.speedBytesPerSec)
                    DownloadStatus.PAUSED -> stringResource(R.string.download_status_paused)
                    DownloadStatus.VERIFYING -> stringResource(R.string.download_status_verifying)
                    DownloadStatus.FAILED -> stringResource(R.string.download_status_failed, task.errorMessage ?: stringResource(R.string.download_status_unknown_error))
                    else -> ""
                }
                Text(statusText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { viewModel.cancelTask(task.packId, task.platform) }) {
                    Text(stringResource(R.string.btn_cancel), style = MaterialTheme.typography.bodySmall)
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
                            stringResource(R.string.hl_needs_import),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    IconButton(onClick = { onUninstall(pack.catalog.identifier, platform) }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_uninstall), modifier = androidx.compose.ui.Modifier.padding(0.dp))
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
                    stringResource(R.string.delisted_version_info, info.version),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete))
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
                Text(stringResource(R.string.switched_route_label, route.trainSummary), style = MaterialTheme.typography.bodySmall)
                Text(
                    stringResource(R.string.switched_route_parent, route.parentPackId),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete))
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
                Text(formatSize(file.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete))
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
