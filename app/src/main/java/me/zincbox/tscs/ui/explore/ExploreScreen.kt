package me.zincbox.tscs.ui.explore

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.ui.component.PackCard

@Composable
fun ExploreScreen(
    searchQuery: String,
    onPackClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRequestFullReload: () -> Unit = {},
    viewModel: ExploreViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val listState = rememberLazyListState()

    LaunchedEffect(searchQuery) { viewModel.setSearchQuery(searchQuery) }

    // Scroll to top only when filters actually change (not on initial composition)
    var prevFilterKey by rememberSaveable {
        mutableStateOf("${state.platformFilter}|${state.installFilter}|${state.sortByPop}|${state.searchQuery}")
    }
    val currentFilterKey = "${state.platformFilter}|${state.installFilter}|${state.sortByPop}|${state.searchQuery}"
    LaunchedEffect(currentFilterKey) {
        if (currentFilterKey != prevFilterKey) {
            prevFilterKey = currentFilterKey
            listState.scrollToItem(0)
        }
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRequestFullReload,
        modifier = modifier.fillMaxSize(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ── Filter chips row ─────────────────────────────────────
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                // Sort toggle chip
                FilterChip(
                    selected = state.sortByPop,
                    onClick = { viewModel.togglePopSort() },
                    label = { Text(stringResource(if (state.sortByPop) R.string.explore_sort_popularity else R.string.explore_sort_time)) },
                )

                Spacer(Modifier.width(6.dp))

                // Platform dropdown chip
                PlatformDropdownChip(
                    selected = state.platformFilter,
                    onSelected = { viewModel.setPlatformFilter(it) },
                )

                Spacer(Modifier.width(6.dp))

                // Install status dropdown chip
                InstallStatusDropdownChip(
                    selected = state.installFilter,
                    onSelected = { viewModel.setInstallFilter(it) },
                )
            }

            // ── Scrollable content ─────────────────────────────────
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // Offline banner
                if (state.isOffline) {
                    item(key = "offline", contentType = "banner") {
                        ExploreBanner(
                            icon = Icons.Default.WifiOff,
                            message = stringResource(R.string.explore_banner_offline),
                            action = {
                                TextButton(onClick = onRequestFullReload) {
                                    Text(stringResource(R.string.common_btn_refresh_data))
                                }
                            },
                        )
                    }
                }

                // Non-critical warnings banner
                if (state.nonCriticalWarnings.isNotEmpty()) {
                    item(key = "warnings", contentType = "banner") {
                        ExploreBanner(
                            icon = Icons.Default.Warning,
                            messages = state.nonCriticalWarnings.map { stringResource(it.messageResId) },
                            action = {
                                TextButton(onClick = onRequestFullReload) {
                                    Text(stringResource(R.string.common_btn_refresh_data))
                                }
                            },
                        )
                    }
                }

                // Device notice banner
                val devNotice = state.devNotice
                if (!devNotice.isNullOrBlank()) {
                    item(key = "notice", contentType = "banner") {
                        ExploreBanner(
                            icon = Icons.Default.Info,
                            message = devNotice,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }

                // Pack list
                items(
                    items = state.filteredPacks,
                    key = { it.catalog.identifier },
                    contentType = { "pack" },
                ) { pack ->
                    PackCard(
                        pack = pack,
                        effectivePlatform = state.effectivePlatform,
                        preferEnglish = state.preferEnglish,
                        onClick = { onPackClick(pack.catalog.identifier) },
                    )
                }

                if (state.filteredPacks.isEmpty()) {
                    item(key = "empty", contentType = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = stringResource(if (state.searchQuery.isNotBlank()) R.string.common_empty_no_match else R.string.explore_empty_no_data),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ── Filter Dropdown Chips ───────────────────────────────────────────

@Composable
private fun PlatformDropdownChip(
    selected: GamePlatform?,
    onSelected: (GamePlatform?) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val label = when (selected) {
        null -> stringResource(R.string.common_filter_label_platform)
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
                text = { Text(stringResource(R.string.common_filter_all)) },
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

@Composable
private fun InstallStatusDropdownChip(
    selected: InstallFilter,
    onSelected: (InstallFilter) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val label = when (selected) {
        InstallFilter.ALL -> stringResource(R.string.explore_filter_label_status)
        InstallFilter.UPDATABLE -> stringResource(R.string.explore_filter_updatable)
        InstallFilter.NOT_INSTALLED -> stringResource(R.string.explore_filter_not_installed)
        InstallFilter.INSTALLED -> stringResource(R.string.explore_filter_installed)
    }

    Box {
        FilterChip(
            selected = selected != InstallFilter.ALL,
            onClick = { expanded = true },
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            InstallFilter.entries.forEach { f ->
                val text = when (f) {
                    InstallFilter.ALL -> stringResource(R.string.common_filter_all)
                    InstallFilter.UPDATABLE -> stringResource(R.string.explore_filter_updatable)
                    InstallFilter.NOT_INSTALLED -> stringResource(R.string.explore_filter_not_installed)
                    InstallFilter.INSTALLED -> stringResource(R.string.explore_filter_installed)
                }
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = { onSelected(f); expanded = false },
                )
            }
        }
    }
}

// ── Banner ──────────────────────────────────────────────────────────

@Composable
private fun ExploreBanner(
    icon: ImageVector,
    message: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.errorContainer,
    contentColor: Color = MaterialTheme.colorScheme.onErrorContainer,
    action: (@Composable () -> Unit)? = null,
) {
    ExploreBanner(
        icon = icon,
        messages = listOf(message),
        modifier = modifier,
        containerColor = containerColor,
        contentColor = contentColor,
        action = action,
    )
}

@Composable
private fun ExploreBanner(
    icon: ImageVector,
    messages: List<String>,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.errorContainer,
    contentColor: Color = MaterialTheme.colorScheme.onErrorContainer,
    action: (@Composable () -> Unit)? = null,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                messages.forEach { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor,
                    )
                }
            }
            if (action != null) {
                action()
            }
        }
    }
}
