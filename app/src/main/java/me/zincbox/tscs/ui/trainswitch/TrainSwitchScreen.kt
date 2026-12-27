package me.zincbox.tscs.ui.trainswitch

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Train
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import me.zincbox.tscs.R
import me.zincbox.tscs.domain.model.LocalPackInfo
import me.zincbox.tscs.domain.model.SwitchResult
import me.zincbox.tscs.domain.usecase.TrainSwitchEngine
import me.zincbox.tscs.ui.component.TscsTopAppBar
import me.zincbox.tscs.ui.component.richtext.MarkdownText
import me.zincbox.tscs.ui.theme.OnAppBarTeal
import java.util.Locale

private const val TOTAL_STEPS = 4
private val pageHorizontalPadding = 20.dp

@Composable
fun TrainSwitchScreen(
    preSelectedRoutePackId: String?,
    onNavigateBack: () -> Unit,
    onBusyChanged: (Boolean) -> Unit,
    onRegisterCancel: ((() -> Unit)?) -> Unit,
    viewModel: TrainSwitchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.initialize(preSelectedRoutePackId)
    }

    LaunchedEffect(state.isRunning) {
        onBusyChanged(state.isRunning)
    }

    val latestOnBusyChanged by rememberUpdatedState(onBusyChanged)
    val latestOnRegisterCancel by rememberUpdatedState(onRegisterCancel)

    DisposableEffect(viewModel) {
        latestOnRegisterCancel { viewModel.cancelOperation() }
        onDispose {
            latestOnRegisterCancel(null)
            latestOnBusyChanged(false)
        }
    }

    var showCancelDialog by rememberSaveable { mutableStateOf(false) }

    // Auto-dismiss the cancel dialog when the task finishes on its own
    LaunchedEffect(state.isRunning) {
        if (!state.isRunning) showCancelDialog = false
    }

    BackHandler(enabled = state.isRunning) { showCancelDialog = true }

    if (showCancelDialog) {
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            title = { Text(stringResource(R.string.train_switch_dialog_cancel_title)) },
            text = { Text(stringResource(R.string.train_switch_dialog_cancel_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showCancelDialog = false
                    if (state.isRunning) {
                        viewModel.cancelOperation()
                        onNavigateBack()
                    }
                    // If the task already finished, just dismiss; user will see the result.
                }) {
                    Text(stringResource(R.string.train_switch_btn_cancel_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelDialog = false }) {
                    Text(stringResource(R.string.common_btn_cancel))
                }
            },
        )
    }

    Scaffold(
        topBar = {
            Column {
                TscsTopAppBar(
                    titleContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.train_switch_title))
                            Spacer(Modifier.width(12.dp))
                            Text(
                                stringResource(R.string.train_switch_step_indicator, state.step, TOTAL_STEPS),
                                style = MaterialTheme.typography.labelMedium,
                                color = OnAppBarTeal.copy(alpha = 0.7f),
                            )
                        }
                    },
                    navigationIcon = {
                        if (!state.isRunning) {
                            IconButton(onClick = onNavigateBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_cd_back))
                            }
                        }
                    },
                )
                LinearProgressIndicator(
                    progress = { state.step.toFloat() / TOTAL_STEPS },
                    drawStopIndicator = {},
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) { innerPadding ->
        AnimatedContent(
            targetState = state.step,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            transitionSpec = {
                if (targetState > initialState) {
                    slideInHorizontally { it } togetherWith slideOutHorizontally { -it / 4 }
                } else {
                    slideInHorizontally { -it / 4 } togetherWith slideOutHorizontally { it }
                }
            },
            label = "step",
        ) { step ->
            when (step) {
                1 -> Step1SelectRoutePack(
                    packs = state.h2Packs,
                    isLoading = state.isLoadingPacks,
                    selected = state.selectedRoutePack,
                    onSelect = viewModel::selectRoutePack,
                    onCancel = onNavigateBack,
                    onNext = { viewModel.goToStep(2) },
                )
                2 -> Step2SelectTrainSource(
                    routePack = state.selectedRoutePack,
                    packs = state.h2Packs,
                    selected = state.selectedTrainPack,
                    onSelect = viewModel::selectTrainPack,
                    onBack = { viewModel.goToStep(1) },
                    onNext = { viewModel.goToStep(3) },
                )
                3 -> Step3SelectTrainFolders(
                    routePack = state.selectedRoutePack,
                    trainPack = state.selectedTrainPack,
                    folders = state.availableTrainFolders,
                    selectedTrains = state.selectedTrains,
                    onToggle = viewModel::toggleTrain,
                    onBack = { viewModel.goToStep(2) },
                    onStart = viewModel::startSwitch,
                )
                4 -> Step4Execute(
                    routePack = state.selectedRoutePack,
                    trainPack = state.selectedTrainPack,
                    selectedTrains = state.selectedTrains,
                    isRunning = state.isRunning,
                    progress = state.progress,
                    result = state.result,
                    onRetry = viewModel::retrySwitch,
                    onClose = onNavigateBack,
                )
            }
        }
    }
}

// ── Step 1: Select Route Pack ─────────────────────────────────────

@Composable
private fun Step1SelectRoutePack(
    packs: List<LocalPackInfo>,
    isLoading: Boolean,
    selected: LocalPackInfo?,
    onSelect: (LocalPackInfo) -> Unit,
    onCancel: () -> Unit,
    onNext: () -> Unit,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        if (isLoading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (packs.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.Inventory2, null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        stringResource(R.string.train_switch_empty_no_packs),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = pageHorizontalPadding),
            ) {
                Spacer(Modifier.height(16.dp))
                HintTitle(stringResource(R.string.train_switch_step1_hint))
                Spacer(Modifier.height(12.dp))
                H2OnlyBanner()
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                )
                Spacer(Modifier.height(12.dp))
                PackSearchField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                )
            }

            val filtered = filterPacks(packs, searchQuery)
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = pageHorizontalPadding,
                    top = 12.dp,
                    end = pageHorizontalPadding,
                    bottom = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { it.file.absolutePath }) { pack ->
                    val enabled = pack.isEligibleRoute
                    PackSelectionItem(
                        pack = pack,
                        isSelected = selected?.file?.absolutePath == pack.file.absolutePath,
                        onClick = { if (enabled) onSelect(pack) },
                        enabled = enabled,
                        trailing = if (!enabled) {
                            {
                                Text(
                                    stringResource(R.string.train_switch_badge_unsupported),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                )
                            }
                        } else null,
                    )
                }
            }
        }

        BottomActionBar {
            OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.common_btn_cancel)) }
            Spacer(Modifier.width(12.dp))
            Button(onClick = onNext, enabled = selected != null) {
                Text(stringResource(R.string.common_btn_next))
            }
        }
    }
}

// ── Step 2: Select Train Source Pack ──────────────────────────────

@Composable
private fun Step2SelectTrainSource(
    routePack: LocalPackInfo?,
    packs: List<LocalPackInfo>,
    selected: LocalPackInfo?,
    onSelect: (LocalPackInfo) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = pageHorizontalPadding),
        ) {
            Spacer(Modifier.height(16.dp))
            HintTitle(stringResource(R.string.train_switch_step2_hint))
            Spacer(Modifier.height(12.dp))
            H2OnlyBanner()
            if (routePack != null) {
                Spacer(Modifier.height(12.dp))
                SelectionSummaryCard(routePack = routePack)
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
            )
            Spacer(Modifier.height(12.dp))
            PackSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
            )
        }

        val filtered = filterPacks(packs, searchQuery)
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = pageHorizontalPadding,
                top = 12.dp,
                end = pageHorizontalPadding,
                bottom = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(filtered, key = { it.file.absolutePath }) { pack ->
                val enabled = pack.isEligibleTrainSource
                PackSelectionItem(
                    pack = pack,
                    isSelected = selected?.file?.absolutePath == pack.file.absolutePath,
                    onClick = { if (enabled) onSelect(pack) },
                    enabled = enabled,
                    trailing = if (enabled) {
                        {
                            Text(
                                pluralStringResource(R.plurals.train_switch_train_count, pack.trainFolders.size, pack.trainFolders.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        {
                            Text(
                                stringResource(R.string.train_switch_badge_unsupported),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            )
                        }
                    },
                )
            }
        }

        BottomActionBar {
            OutlinedButton(onClick = onBack) { Text(stringResource(R.string.common_btn_back)) }
            Spacer(Modifier.width(12.dp))
            Button(onClick = onNext, enabled = selected != null) {
                Text(stringResource(R.string.common_btn_next))
            }
        }
    }
}

// ── Step 3: Select Train Folders ─────────────────────────────────

@Composable
private fun Step3SelectTrainFolders(
    routePack: LocalPackInfo?,
    trainPack: LocalPackInfo?,
    folders: List<String>,
    selectedTrains: Set<String>,
    onToggle: (String) -> Unit,
    onBack: () -> Unit,
    onStart: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = pageHorizontalPadding),
        ) {
            Spacer(Modifier.height(16.dp))
            HintTitle(stringResource(R.string.train_switch_step3_hint))
            if (routePack != null || trainPack != null) {
                Spacer(Modifier.height(12.dp))
                SelectionSummaryCard(
                    routePack = routePack,
                    trainPack = trainPack,
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = pageHorizontalPadding,
                top = 12.dp,
                end = pageHorizontalPadding,
                bottom = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(folders, key = { it }) { folder ->
                TrainFolderItem(
                    folder = folder,
                    checked = folder in selectedTrains,
                    onToggle = { onToggle(folder) },
                )
            }
        }

        BottomActionBar {
            OutlinedButton(onClick = onBack) { Text(stringResource(R.string.common_btn_back)) }
            Spacer(Modifier.width(12.dp))
            Button(onClick = onStart, enabled = selectedTrains.isNotEmpty()) {
                Text(stringResource(R.string.train_switch_btn_start))
            }
        }
    }
}

// ── Step 4: Execute ──────────────────────────────────────────────

@Composable
private fun Step4Execute(
    routePack: LocalPackInfo?,
    trainPack: LocalPackInfo?,
    selectedTrains: Set<String>,
    isRunning: Boolean,
    progress: TrainSwitchEngine.Progress?,
    result: SwitchResult?,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        // Pinned: one compact summary of everything that is about to be applied.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = pageHorizontalPadding),
        ) {
            Spacer(Modifier.height(16.dp))
            SelectionSummaryCard(
                routePack = routePack,
                trainPack = trainPack,
                selectedTrains = selectedTrains,
            )
        }

        // Progress / Result area
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isRunning -> {
                    val progressFraction = if (progress != null && progress.total > 0) {
                        progress.current.toFloat() / progress.total
                    } else 0f
                    val phaseText = when (progress?.phase) {
                        TrainSwitchEngine.SwitchPhase.PREPARE -> stringResource(R.string.train_switch_phase_prepare)
                        TrainSwitchEngine.SwitchPhase.COPY_RAILWAY -> stringResource(R.string.train_switch_phase_copy_railway)
                        TrainSwitchEngine.SwitchPhase.COPY_TRAIN -> stringResource(R.string.train_switch_phase_copy_train)
                        TrainSwitchEngine.SwitchPhase.REWRITE_ROUTES -> stringResource(R.string.train_switch_phase_rewrite)
                        TrainSwitchEngine.SwitchPhase.FINALIZE -> stringResource(R.string.train_switch_phase_finalize)
                        null -> stringResource(R.string.train_switch_phase_prepare)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = pageHorizontalPadding),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(64.dp))
                        Spacer(Modifier.height(16.dp))
                        Text(phaseText, style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (progress != null && progress.total > 0) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${progress.current} / ${progress.total}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                result is SwitchResult.Success -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = pageHorizontalPadding),
                    ) {
                        Icon(
                            Icons.Default.CheckCircle, null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.train_switch_status_done),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                result is SwitchResult.Error -> {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = pageHorizontalPadding)
                            .fillMaxWidth(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Error, null,
                                modifier = Modifier.size(24.dp),
                                tint = MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.train_switch_status_failed),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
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
                                    text = result.message,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom action bar — consistent across all states
        BottomActionBar {
            when {
                isRunning -> {
                    // No buttons during progress
                }
                result is SwitchResult.Success -> {
                    Button(onClick = onClose) { Text(stringResource(R.string.common_btn_done)) }
                }
                result is SwitchResult.Error -> {
                    OutlinedButton(onClick = onClose) { Text(stringResource(R.string.common_btn_done)) }
                    Spacer(Modifier.width(12.dp))
                    Button(onClick = onRetry) { Text(stringResource(R.string.common_btn_retry)) }
                }
            }
        }
    }
}

// ── Shared Components ────────────────────────────────────────────

@Composable
private fun HintTitle(markdown: String) {
    MarkdownText(
        markdown = markdown,
        bodyStyle = MaterialTheme.typography.titleMedium.copy(
            color = MaterialTheme.colorScheme.onSurface,
        ),
    )
}

@Composable
private fun SelectionRowSurface(
    isSelected: Boolean,
    content: @Composable () -> Unit,
) {
    if (isSelected) {
        val colors = MaterialTheme.colorScheme
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = colors.secondaryContainer,
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
        ) {
            content()
        }
    } else {
        Box(Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun PackSelectionItem(
    pack: LocalPackInfo,
    isSelected: Boolean,
    onClick: () -> Unit,
    trailing: @Composable (() -> Unit)?,
    enabled: Boolean = true,
) {
    val alpha = if (enabled) 1f else 0.45f
    SelectionRowSurface(isSelected = isSelected) {
        ListItem(
            supportingContent = {
                Text(
                    "v${pack.version} · ${formatSize(pack.sizeBytes)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                )
            },
            leadingContent = {
                RadioButton(selected = isSelected, onClick = onClick, enabled = enabled)
            },
            trailingContent = trailing,
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = PaddingValues(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Text(
                pack.displayName,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            )
        }
    }
}

@Composable
private fun TrainFolderItem(
    folder: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    SelectionRowSurface(isSelected = checked) {
        ListItem(
            leadingContent = {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { onToggle() },
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = PaddingValues(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Text(
                text = folder,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

private data class SelectionSummaryRow(
    val icon: ImageVector,
    val label: String,
    val value: String,
    val maxLines: Int = 2,
)

@Composable
private fun SelectionSummaryCard(
    routePack: LocalPackInfo?,
    modifier: Modifier = Modifier,
    trainPack: LocalPackInfo? = null,
    selectedTrains: Set<String>? = null,
) {
    val rows = mutableListOf<SelectionSummaryRow>()
    if (routePack != null) {
        rows += SelectionSummaryRow(
            icon = Icons.Outlined.Route,
            label = stringResource(R.string.train_switch_label_route_source),
            value = routePack.displayName,
        )
    }
    if (trainPack != null) {
        rows += SelectionSummaryRow(
            icon = Icons.Outlined.Train,
            label = stringResource(R.string.train_switch_label_train_source),
            value = trainPack.displayName,
        )
    }
    if (selectedTrains != null) {
        rows += SelectionSummaryRow(
            icon = Icons.Outlined.Checklist,
            label = stringResource(R.string.train_switch_label_selected_trains),
            value = selectedTrains.sorted().joinToString(", "),
            maxLines = 2,
        )
    }
    if (rows.isEmpty()) return

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            rows.forEachIndexed { index, row ->
                if (index > 0) {
                    Spacer(Modifier.height(8.dp))
                }
                SelectionSummaryRowView(row)
            }
        }
    }
}

@Composable
private fun SelectionSummaryRowView(row: SelectionSummaryRow) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = row.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = row.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = row.value,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = row.maxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun H2OnlyBanner() {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(
                Icons.Default.Info, null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.train_switch_banner_hmmsim2_only),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun PackSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.train_switch_search_placeholder)) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun BottomActionBar(content: @Composable () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = pageHorizontalPadding, vertical = 12.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

private fun filterPacks(packs: List<LocalPackInfo>, query: String): List<LocalPackInfo> {
    if (query.isBlank()) return packs
    val q = query.trim().lowercase()
    return packs.filter {
        it.displayName.lowercase().contains(q) || it.packId.lowercase().contains(q)
    }
}

private fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) {
        String.format(Locale.ROOT, "%.1f GB", mb / 1024.0)
    } else {
        String.format(Locale.ROOT, "%.1f MB", mb)
    }
}
