package me.zincbox.tscs.ui.trainswitch

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import me.zincbox.tscs.R
import me.zincbox.tscs.domain.model.LocalPackInfo
import me.zincbox.tscs.domain.model.SwitchResult
import me.zincbox.tscs.domain.usecase.TrainSwitchEngine

private const val TOTAL_STEPS = 4

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrainSwitchScreen(
    preSelectedRoutePackId: String?,
    onNavigateBack: () -> Unit,
    onBusyChanged: (Boolean) -> Unit,
    onLaunchGame: () -> Unit,
    viewModel: TrainSwitchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.initialize(preSelectedRoutePackId)
    }

    LaunchedEffect(state.isRunning) {
        onBusyChanged(state.isRunning)
    }

    // Block back during running operation
    BackHandler(enabled = state.isRunning) { /* blocked */ }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.train_switch_title))
                            Spacer(Modifier.width(12.dp))
                            Text(
                                stringResource(R.string.train_switch_step_indicator, state.step, TOTAL_STEPS),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    navigationIcon = {
                        if (!state.isRunning) {
                            IconButton(onClick = onNavigateBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back))
                            }
                        }
                    },
                )
                LinearProgressIndicator(
                    progress = { state.step.toFloat() / TOTAL_STEPS },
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
                    packs = state.h2Packs.filter { it.canSwitchTrain },
                    isLoading = state.isLoadingPacks,
                    selected = state.selectedRoutePack,
                    onSelect = viewModel::selectRoutePack,
                    onCancel = onNavigateBack,
                    onNext = { viewModel.goToStep(2) },
                )
                2 -> Step2SelectTrainSource(
                    routePack = state.selectedRoutePack,
                    packs = state.h2Packs.filter { it.isValidHmmsimPack },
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
                    onRemove = viewModel::removeTrain,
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
                    onLaunchGame = onLaunchGame,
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
    Column(Modifier.fillMaxSize()) {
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
                        stringResource(R.string.train_switch_no_eligible_packs),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                }
            }
        } else {
            Text(
                stringResource(R.string.train_switch_step1_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
            ) {
                items(packs, key = { it.file.absolutePath }) { pack ->
                    PackSelectionItem(
                        pack = pack,
                        isSelected = selected?.file?.absolutePath == pack.file.absolutePath,
                        onClick = { onSelect(pack) },
                        trailing = null,
                    )
                }
            }
        }

        BottomActionBar {
            OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.btn_cancel)) }
            Spacer(Modifier.width(12.dp))
            Button(onClick = onNext, enabled = selected != null) {
                Text(stringResource(R.string.btn_next))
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
    Column(Modifier.fillMaxSize()) {
        if (routePack != null) {
            SelectedPackInfoCard(
                label = stringResource(R.string.train_switch_step1_title),
                pack = routePack,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        Text(
            stringResource(R.string.train_switch_step2_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(packs, key = { it.file.absolutePath }) { pack ->
                PackSelectionItem(
                    pack = pack,
                    isSelected = selected?.file?.absolutePath == pack.file.absolutePath,
                    onClick = { onSelect(pack) },
                    trailing = {
                        Text(
                            stringResource(R.string.train_switch_train_count, pack.trainFolders.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
            }
        }

        BottomActionBar {
            OutlinedButton(onClick = onBack) { Text(stringResource(R.string.btn_back)) }
            Spacer(Modifier.width(12.dp))
            Button(onClick = onNext, enabled = selected != null) {
                Text(stringResource(R.string.btn_next))
            }
        }
    }
}

// ── Step 3: Select Train Folders ─────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Step3SelectTrainFolders(
    routePack: LocalPackInfo?,
    trainPack: LocalPackInfo?,
    folders: List<String>,
    selectedTrains: Set<String>,
    onToggle: (String) -> Unit,
    onRemove: (String) -> Unit,
    onBack: () -> Unit,
    onStart: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (routePack != null && trainPack != null) {
                Text(
                    "${routePack.displayName}  ←  ${trainPack.displayName}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
            }
            Text(
                stringResource(R.string.train_switch_step3_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (selectedTrains.isNotEmpty()) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (train in selectedTrains.sorted()) {
                    AssistChip(
                        onClick = { onRemove(train) },
                        label = { Text(train) },
                        leadingIcon = {
                            Icon(Icons.Default.Train, null, modifier = Modifier.size(16.dp))
                        },
                    )
                }
            }
        }

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(folders, key = { it }) { folder ->
                ListItem(
                    headlineContent = { Text(folder) },
                    leadingContent = {
                        Checkbox(
                            checked = folder in selectedTrains,
                            onCheckedChange = { onToggle(folder) },
                        )
                    },
                    modifier = Modifier.clickable { onToggle(folder) },
                )
            }
        }

        BottomActionBar {
            OutlinedButton(onClick = onBack) { Text(stringResource(R.string.btn_back)) }
            Spacer(Modifier.width(12.dp))
            Button(onClick = onStart, enabled = selectedTrains.isNotEmpty()) {
                Text(stringResource(R.string.train_switch_start))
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
    onLaunchGame: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Summary card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.train_switch_step1_title) + ": " + (routePack?.displayName ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.train_switch_step2_title) + ": " + (trainPack?.displayName ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.train_switch_step3_title) + ": " + selectedTrains.sorted().joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(32.dp))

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
            result is SwitchResult.Success -> {
                Icon(
                    Icons.Default.CheckCircle, null,
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.train_switch_done),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onClose) {
                        Text(stringResource(R.string.btn_close))
                    }
                    Button(onClick = onLaunchGame) {
                        Icon(Icons.Default.RocketLaunch, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.fab_launch_hmmsim2))
                    }
                }
            }
            result is SwitchResult.Error -> {
                Icon(
                    Icons.Default.Error, null,
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    result.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onClose) {
                        Text(stringResource(R.string.btn_close))
                    }
                    Button(onClick = onRetry) {
                        Text(stringResource(R.string.btn_retry))
                    }
                }
            }
        }
    }
}

// ── Shared Components ────────────────────────────────────────────

@Composable
private fun PackSelectionItem(
    pack: LocalPackInfo,
    isSelected: Boolean,
    onClick: () -> Unit,
    trailing: @Composable (() -> Unit)?,
) {
    ListItem(
        headlineContent = {
            Text(pack.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text("v${pack.version} · ${formatSize(pack.sizeBytes)}")
        },
        leadingContent = {
            RadioButton(selected = isSelected, onClick = onClick)
        },
        trailingContent = trailing,
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun SelectedPackInfoCard(
    label: String,
    pack: LocalPackInfo,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(
                pack.displayName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "v${pack.version} · ${formatSize(pack.sizeBytes)}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun BottomActionBar(content: @Composable () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

private fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) {
        String.format("%.1f GB", mb / 1024.0)
    } else {
        String.format("%.1f MB", mb)
    }
}
