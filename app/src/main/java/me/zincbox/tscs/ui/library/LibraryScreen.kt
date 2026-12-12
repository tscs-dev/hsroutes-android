package me.zincbox.tscs.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.storage.ParsedLocalFile
import me.zincbox.tscs.domain.model.DelistedPackInfo
import me.zincbox.tscs.domain.model.DownloadTaskState
import me.zincbox.tscs.domain.model.RichPack
import me.zincbox.tscs.ui.component.LegacyAppBanner
import me.zincbox.tscs.ui.component.PlatformBadge
import me.zincbox.tscs.ui.component.BadgeStatus

@Composable
fun LibraryScreen(
    searchQuery: String,
    onPackClick: (String) -> Unit,
    onNavigateToTrainSwitch: () -> Unit = {},
    onImportZip: (Uri) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var deleteTarget by remember { mutableStateOf<DeleteTarget?>(null) }
    val listState = rememberLazyListState()

    val zipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) onImportZip(uri)
    }

    LaunchedEffect(searchQuery) { viewModel.setSearchQuery(searchQuery) }

    // Scroll to top only when filters actually change
    var prevFilterKey by rememberSaveable {
        mutableStateOf("${state.platformFilter}|$searchQuery")
    }
    val currentFilterKey = "${state.platformFilter}|$searchQuery"
    LaunchedEffect(currentFilterKey) {
        if (currentFilterKey != prevFilterKey) {
            prevFilterKey = currentFilterKey
            listState.scrollToItem(0)
        }
    }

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

    Column(modifier = modifier.fillMaxSize()) {
        // ── Pinned filter row (outside LazyColumn) ───────────────────
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            LibraryPlatformDropdownChip(
                selected = state.platformFilter,
                onSelected = { viewModel.setPlatformFilter(it) },
            )
        }

        // ── Scrollable content ───────────────────────────────────────
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // Legacy app banner (above action buttons)
            if (state.hasLegacyApp) {
                item(key = "legacy") { LegacyAppBanner() }
            }

            // Update reminder banner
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
                            )
                        }
                    }
                }
            }

            // Actions row
            item(key = "actions") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(onClick = {
                        zipPickerLauncher.launch(arrayOf(
                            "application/zip",
                            "application/x-zip-compressed",
                            "application/octet-stream",
                        ))
                    }) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.btn_import_zip))
                    }
                    FilledTonalButton(onClick = onNavigateToTrainSwitch) {
                        Icon(Icons.Default.SwapHoriz, null)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.btn_train_switch))
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { viewModel.refreshInventory() }) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.cd_refresh))
                    }
                }
            }

            // Active downloads
            if (state.activeTasks.isNotEmpty()) {
                item(key = "dl_header") { SectionHeader(stringResource(R.string.section_download_queue)) }
                items(state.activeTasks, key = { "dl_${it.packId}_${it.platform}" }) { task ->
                    DownloadTaskRow(task = task, viewModel = viewModel)
                }
            }

            // ── Flat list: installed → delisted → orphaned → unmanaged ──

            items(state.matchedPacks, key = { "m_${it.catalog.identifier}" }) { pack ->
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
                    onDeleteSwitched = { sr ->
                        deleteTarget = DeleteTarget(
                            message = context.getString(R.string.confirm_delete_switched, sr.trainSummary),
                            onConfirm = { viewModel.deleteFile(sr.file) },
                        )
                    },
                )
            }

            items(state.delistedPacks, key = { "d_${it.packId}_${it.platform}" }) { pack ->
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

            items(state.orphanedSwitched, key = { "o_${it.file.absolutePath}" }) { sr ->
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

            items(state.unmanagedFiles, key = { "u_${it.file.absolutePath}" }) { uf ->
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
}

// ── Platform dropdown chip for Library ──────────────────────────────

@Composable
private fun LibraryPlatformDropdownChip(
    selected: GamePlatform?,
    onSelected: (GamePlatform?) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val label = when (selected) {
        null -> stringResource(R.string.filter_label_platform)
        GamePlatform.HMMSIM -> "H2"
        GamePlatform.HMMSIM_LEGACY -> "HL"
    }
    Box {
        FilterChip(
            selected = selected != null,
            onClick = { expanded = true },
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.filter_all)) },
                onClick = { onSelected(null); expanded = false },
            )
            DropdownMenuItem(
                text = { Text("H2") },
                onClick = { onSelected(GamePlatform.HMMSIM); expanded = false },
            )
            DropdownMenuItem(
                text = { Text("HL") },
                onClick = { onSelected(GamePlatform.HMMSIM_LEGACY); expanded = false },
            )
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
    val isFailed = task.status == DownloadStatus.FAILED

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = if (isFailed) CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f),
        ) else CardDefaults.cardColors(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlatformBadge(
                    platform = task.platform,
                    status = if (isFailed) BadgeStatus.NOT_INSTALLED else BadgeStatus.DOWNLOADING,
                )
                Spacer(Modifier.width(8.dp))
                Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("v${task.targetVersion}", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(4.dp))

            if (isFailed) {
                // Failed state: status header + full-width error detail block
                Text(
                    text = stringResource(R.string.download_status_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!task.errorMessage.isNullOrBlank()) {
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
                    TextButton(onClick = { viewModel.cancelTask(task.packId, task.platform) }) {
                        Text(stringResource(R.string.btn_cancel), style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                // Normal (non-failed) state
                LinearProgressIndicator(
                    progress = { task.progress },
                    drawStopIndicator = {},
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(2.dp))
                Row {
                    val statusText = when (task.status) {
                        DownloadStatus.PENDING -> stringResource(R.string.download_status_pending)
                        DownloadStatus.RUNNING -> formatSpeed(task.speedBytesPerSec)
                        DownloadStatus.PAUSED -> stringResource(R.string.download_status_paused)
                        DownloadStatus.VERIFYING -> stringResource(R.string.download_status_verifying)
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
}

/**
 * Installed pack card with two layouts:
 * - Single platform: compact card with actions vertically centred in the card.
 * - Multi platform: title row + divider-separated platform rows.
 */
@Composable
private fun InstalledPackCard(
    pack: RichPack,
    preferEnglish: Boolean,
    effectivePlatform: GamePlatform?,
    onClick: () -> Unit,
    onUninstall: (String, GamePlatform) -> Unit,
    onDeleteSwitched: (ParsedLocalFile.SwitchedRoute) -> Unit = {},
) {
    val name = if (preferEnglish && pack.catalog.nameEn.isNotBlank())
        pack.catalog.nameEn else pack.catalog.nameLo

    val platformsWithFiles = pack.platformStates.filter { (_, ps) -> ps.localFiles.isNotEmpty() }

    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        if (platformsWithFiles.size <= 1) {
            // ── Single-platform compact layout: actions vertically centred ──
            val (platform, pState) = platformsWithFiles.entries.first()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlatformBadge(
                            platform = platform,
                            status = if (pState.hasUpdate) BadgeStatus.HAS_UPDATE else BadgeStatus.INSTALLED_LATEST,
                            isEffective = platform == effectivePlatform,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(4.dp))
                    val statusText = buildLocalStatusText(platform, pState)
                    Text(statusText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (pState.hasUpdate) {
                    OutlinedButton(onClick = onClick) {
                        Text(stringResource(R.string.btn_update))
                    }
                    Spacer(Modifier.width(4.dp))
                }
                IconButton(onClick = { onUninstall(pack.catalog.identifier, platform) }) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_uninstall))
                }
            }
        } else {
            // ── Multi-platform layout: title + divider-separated rows ──
            Column(modifier = Modifier.padding(12.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                for ((_, entry) in platformsWithFiles.entries.withIndex()) {
                    val (platform, pState) = entry
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlatformBadge(
                            platform = platform,
                            status = if (pState.hasUpdate) BadgeStatus.HAS_UPDATE else BadgeStatus.INSTALLED_LATEST,
                            isEffective = platform == effectivePlatform,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            val statusText = buildLocalStatusText(platform, pState)
                            Text(statusText, style = MaterialTheme.typography.bodySmall)
                            if (platform == GamePlatform.HMMSIM_LEGACY) {
                                Text(
                                    stringResource(R.string.hl_needs_import),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (pState.hasUpdate) {
                            OutlinedButton(onClick = onClick) {
                                Text(stringResource(R.string.btn_update))
                            }
                            Spacer(Modifier.width(4.dp))
                        }
                        IconButton(onClick = { onUninstall(pack.catalog.identifier, platform) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_uninstall))
                        }
                    }
                }
            }
        }

        // ── Switched route sub-items attached to this pack ──
        // Intercept clicks so they don't bubble up to the card's onClick (detail page)
        val allSwitched = pack.platformStates.values.flatMap { it.switchedRoutes }
        if (allSwitched.isNotEmpty()) {
            HorizontalDivider()
            Column(
                modifier = Modifier
                    .clickable(
                        indication = null,
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    ) { /* consume click – do not open detail page */ }
                    .padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
            ) {
                for (sr in allSwitched) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Train,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = sr.trainSummary,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        IconButton(
                            onClick = { onDeleteSwitched(sr) },
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = stringResource(R.string.cd_delete),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun buildLocalStatusText(
    platform: GamePlatform,
    pState: me.zincbox.tscs.domain.model.PlatformLocalState,
): String {
    val version = pState.installedVersion ?: return stringResource(R.string.detail_not_installed)
    return when {
        pState.hasUpdate -> stringResource(R.string.detail_has_update, pState.latestRemoteVersion ?: "")
        platform == GamePlatform.HMMSIM_LEGACY -> stringResource(R.string.detail_downloaded_hl, version)
        else -> stringResource(R.string.detail_installed, version)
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
