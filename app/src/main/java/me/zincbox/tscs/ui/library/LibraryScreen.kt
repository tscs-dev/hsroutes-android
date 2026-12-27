package me.zincbox.tscs.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.chooseBilingual
import me.zincbox.tscs.domain.model.RichPack
import me.zincbox.tscs.ui.component.LegacyAppBanner

@Composable
fun LibraryScreen(
    searchQuery: String,
    onPackClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToTrainSwitch: () -> Unit = {},
    onImportZip: (Uri) -> Unit = {},
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val listState = rememberLazyListState()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Refresh when this tab enters composition while already resumed, and again whenever
    // the activity resumes (for example after the user returns from the system uninstall UI).
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshLegacyAppPresence()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var deleteTargetConfirmation by remember { mutableStateOf<DeleteTargetConfirmation?>(null) }
    var sortOrder by rememberSaveable { mutableStateOf(LibrarySortOrder.DEFAULT) }
    var updatableOnly by rememberSaveable { mutableStateOf(false) }

    // Collapsible sections (all expanded by default)
    var queueExpanded by rememberSaveable { mutableStateOf(true) }
    var installedExpanded by rememberSaveable { mutableStateOf(true) }
    var otherFilesExpanded by rememberSaveable { mutableStateOf(true) }

    val zipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) onImportZip(uri)
    }

    LaunchedEffect(searchQuery) { viewModel.setSearchQuery(searchQuery) }

    // Automatically turn off updatable filter when no updates remain
    LaunchedEffect(state.totalUpdatable) {
        if (state.totalUpdatable == 0 && updatableOnly) {
            updatableOnly = false
        }
    }

    // Scroll to top when filter or sort changes
    val currentFilterKey = "${state.platformFilter}|$searchQuery|$sortOrder|$updatableOnly"
    var prevFilterKey by rememberSaveable { mutableStateOf(currentFilterKey) }
    LaunchedEffect(currentFilterKey) {
        if (currentFilterKey != prevFilterKey) {
            prevFilterKey = currentFilterKey
            listState.scrollToItem(0)
        }
    }

    // ── Derived sorted & filtered lists ──────────────────────────────────────
    val displayedPacks = remember(state.matchedPacks, sortOrder, updatableOnly, state.preferEnglish) {
        val filtered = if (updatableOnly) {
            state.matchedPacks.filter { it.hasAnyUpdate }
        } else {
            state.matchedPacks
        }
        when (sortOrder) {
            LibrarySortOrder.DEFAULT -> filtered.sortedWith(
                compareByDescending<RichPack> { it.hasAnyUpdate }
                    .thenByDescending { it.localLastModifiedMillis },
            )
            LibrarySortOrder.RECENT -> filtered.sortedByDescending { it.localLastModifiedMillis }
            LibrarySortOrder.SIZE_DESC -> filtered.sortedByDescending { it.localTotalSizeBytes }
            LibrarySortOrder.NAME -> filtered.sortedWith(
                compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName(state.preferEnglish) },
            )
        }
    }

    val otherLocalItems = remember(
        state.delistedPacks,
        state.orphanedSwitched,
        state.unmanagedFiles,
        sortOrder,
        updatableOnly,
    ) {
        if (updatableOnly) {
            emptyList()
        } else {
            val combined = buildList {
                state.delistedPacks.forEach { add(OtherLocalItem.Delisted(it)) }
                state.orphanedSwitched.forEach { add(OtherLocalItem.Orphaned(it)) }
                state.unmanagedFiles.forEach { add(OtherLocalItem.Unmanaged(it)) }
            }
            when (sortOrder) {
                LibrarySortOrder.DEFAULT,
                LibrarySortOrder.RECENT,
                    -> combined.sortedByDescending { it.lastModifiedMillis }
                LibrarySortOrder.SIZE_DESC -> combined.sortedByDescending { it.sizeBytes }
                LibrarySortOrder.NAME -> combined.sortedWith(
                    compareBy(String.CASE_INSENSITIVE_ORDER) { it.sortName },
                )
            }
        }
    }

    val installedTotalBytes = remember(displayedPacks) {
        displayedPacks.sumOf { it.localTotalSizeBytes }
    }
    val otherTotalBytes = remember(otherLocalItems) {
        otherLocalItems.sumOf { it.sizeBytes }
    }

    // ── Delete confirmation dialog ───────────────────────────────────────────
    deleteTargetConfirmation?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTargetConfirmation = null },
            title = { Text(stringResource(R.string.library_dialog_delete_title)) },
            text = { Text(stringResource(target.messageRes, *target.formatArgs.toTypedArray())) },
            confirmButton = {
                TextButton(
                    onClick = {
                        target.onConfirm()
                        deleteTargetConfirmation = null
                    },
                ) {
                    Text(
                        text = stringResource(R.string.common_btn_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetConfirmation = null }) {
                    Text(stringResource(R.string.common_btn_cancel))
                }
            },
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // ── Pinned filter & sort bar ─────────────────────────────────────────
        LibraryFilterBar(
            platformFilter = state.platformFilter,
            onPlatformSelected = { viewModel.setPlatformFilter(it) },
            sortOrder = sortOrder,
            onSortSelected = { sortOrder = it },
            totalUpdatable = state.totalUpdatable,
            updatableOnly = updatableOnly,
            onToggleUpdatableOnly = { updatableOnly = !updatableOnly },
        )

        // ── Scrollable content ───────────────────────────────────────────────
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "top_header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AnimatedVisibility(
                        visible = state.hasLegacyApp,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Box(modifier = Modifier.padding(bottom = 8.dp)) {
                            LegacyAppBanner()
                        }
                    }

                    AnimatedVisibility(
                        visible = state.totalUpdatable > 0 && !updatableOnly,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Box(modifier = Modifier.padding(bottom = 8.dp)) {
                            LibraryUpdateBanner(
                                updatableCount = state.totalUpdatable,
                                onViewUpdates = { updatableOnly = true },
                            )
                        }
                    }

                    LibraryToolsRow(
                        onImportZip = {
                            zipPickerLauncher.launch(
                                arrayOf(
                                    "application/zip",
                                    "application/x-zip-compressed",
                                    "application/octet-stream",
                                ),
                            )
                        },
                        onNavigateToTrainSwitch = onNavigateToTrainSwitch,
                        onRefresh = { viewModel.refreshInventory() },
                    )
                }
            }

            // ── Section 1: Download queue (stays visible even during updatable filter) ──
            if (state.activeTasks.isNotEmpty()) {
                item(key = "sec_queue") {
                    LibrarySectionHeader(
                        title = stringResource(R.string.library_section_download_queue),
                        itemCount = state.activeTasks.size,
                        expanded = queueExpanded,
                        onToggle = { queueExpanded = !queueExpanded },
                    )
                }
                if (queueExpanded) {
                    items(
                        items = state.activeTasks,
                        key = { "dl_${it.packId}_${it.platform}" },
                    ) { task ->
                        DownloadQueueCard(
                            task = task,
                            preferEnglish = state.preferEnglish,
                            onPackClick = { onPackClick(task.packId) },
                            onCancel = { viewModel.cancelTask(task.packId, task.platform) },
                            onPause = { viewModel.pauseTask(task.packId, task.platform) },
                            onResume = { viewModel.resumeTask(task.packId, task.platform) },
                            onRetry = { viewModel.retryTask(task.packId, task.platform) },
                        )
                    }
                }
            }

            // ── Section 2: Installed catalog packs ───────────────────────────
            if (displayedPacks.isNotEmpty()) {
                item(key = "sec_installed") {
                    LibrarySectionHeader(
                        title = stringResource(R.string.library_section_installed),
                        itemCount = displayedPacks.size,
                        totalSizeBytes = installedTotalBytes,
                        expanded = installedExpanded,
                        onToggle = { installedExpanded = !installedExpanded },
                    )
                }
                if (installedExpanded) {
                    items(
                        items = displayedPacks,
                        key = { "m_${it.catalog.identifier}" },
                    ) { pack ->
                        InstalledPackCard(
                            pack = pack,
                            preferEnglish = state.preferEnglish,
                            effectivePlatform = state.effectivePlatform,
                            onClick = { onPackClick(pack.catalog.identifier) },
                            onUninstall = { packId, platform ->
                                deleteTargetConfirmation = DeleteTargetConfirmation(
                                    messageRes = R.string.library_dialog_uninstall_message,
                                    formatArgs = listOf(
                                        pack.displayName(state.preferEnglish),
                                        platform.badge,
                                    ),
                                    onConfirm = { viewModel.uninstallPack(packId, platform) },
                                )
                            },
                            onDeleteSwitched = { sr ->
                                deleteTargetConfirmation = DeleteTargetConfirmation(
                                    messageRes = R.string.library_dialog_delete_switched_message,
                                    formatArgs = listOf(
                                        sr.parentPackId,
                                        sr.trainSummary,
                                        sr.platform.badge
                                    ),
                                    onConfirm = { viewModel.deleteFile(sr.file, sr.platform) },
                                )
                            },
                        )
                    }
                }
            }

            // ── Section 3: Other local files (delisted + orphaned + unmanaged) ──
            if (otherLocalItems.isNotEmpty()) {
                item(key = "sec_other") {
                    LibrarySectionHeader(
                        title = stringResource(R.string.library_section_other_files),
                        itemCount = otherLocalItems.size,
                        totalSizeBytes = otherTotalBytes,
                        expanded = otherFilesExpanded,
                        onToggle = { otherFilesExpanded = !otherFilesExpanded },
                    )
                }
                if (otherFilesExpanded) {
                    items(
                        items = otherLocalItems,
                        key = { it.key },
                    ) { item ->
                        when (item) {
                            is OtherLocalItem.Delisted -> DelistedPackCard(
                                info = item.info,
                                onDelete = {
                                    deleteTargetConfirmation = DeleteTargetConfirmation(
                                        messageRes = R.string.library_dialog_delete_pack_message,
                                        formatArgs = listOf(
                                            item.info.packId,
                                            item.info.platform.badge,
                                            item.info.version,
                                        ),
                                        onConfirm = { viewModel.deleteFile(item.info.file, item.info.platform) },
                                    )
                                },
                            )

                            is OtherLocalItem.Orphaned -> OrphanedSwitchedCard(
                                route = item.route,
                                onDelete = {
                                    deleteTargetConfirmation = DeleteTargetConfirmation(
                                        messageRes = R.string.library_dialog_delete_switched_message,
                                        formatArgs = listOf(
                                            item.route.parentPackId,
                                            item.route.trainSummary,
                                            item.route.platform.badge
                                        ),
                                        onConfirm = { viewModel.deleteFile(item.route.file, item.route.platform) },
                                    )
                                },
                            )

                            is OtherLocalItem.Unmanaged -> UnmanagedFileCard(
                                file = item.file,
                                onDelete = {
                                    deleteTargetConfirmation = DeleteTargetConfirmation(
                                        messageRes = R.string.library_dialog_delete_file_message,
                                        formatArgs = listOf(item.file.displayName),
                                        onConfirm = { viewModel.deleteFile(item.file.file, item.file.platform) },
                                    )
                                },
                            )
                        }
                    }
                }
            }

            // ── Empty state ──────────────────────────────────────────────────
            if (displayedPacks.isEmpty() && otherLocalItems.isEmpty() && state.activeTasks.isEmpty()) {
                val hasActiveFilter = searchQuery.isNotBlank() || state.platformFilter != null || updatableOnly
                item(key = "empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(
                                if (hasActiveFilter) R.string.common_empty_no_match else R.string.library_empty_title,
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!hasActiveFilter) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.library_empty_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(Modifier.height(72.dp))
            }
        }
    }
}

private data class DeleteTargetConfirmation(
    @StringRes val messageRes: Int,
    val formatArgs: List<Any> = emptyList(),
    val onConfirm: () -> Unit,
)

private val RichPack.localTotalSizeBytes: Long
    get() = platformStates.values.sumOf { ps ->
        ps.localFiles.sumOf { it.sizeBytes } + ps.switchedRoutes.sumOf { it.sizeBytes }
    }

private val RichPack.localLastModifiedMillis: Long
    get() = platformStates.values.maxOfOrNull { ps ->
        maxOf(
            ps.localFiles.maxOfOrNull { it.lastModifiedMillis } ?: 0L,
            ps.switchedRoutes.maxOfOrNull { it.lastModifiedMillis } ?: 0L,
        )
    } ?: 0L

private fun RichPack.displayName(preferEnglish: Boolean): String =
    chooseBilingual(catalog.nameLo, catalog.nameEn, preferEnglish)
