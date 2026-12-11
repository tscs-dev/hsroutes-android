package me.zincbox.tscs.ui.explore

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import me.zincbox.tscs.R
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.ui.component.PackCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(
    onPackClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExploreViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    var searchActive by rememberSaveable { mutableStateOf(false) }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = { viewModel.refresh() },
        modifier = modifier.fillMaxSize(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ── Fixed top: Search bar ──────────────────────────────
            SearchBar(
                inputField = {
                    SearchBarDefaults.InputField(
                        query = state.searchQuery,
                        onQueryChange = viewModel::setSearchQuery,
                        onSearch = { searchActive = false },
                        expanded = false,
                        onExpandedChange = { },
                        placeholder = { Text(stringResource(R.string.search_placeholder)) },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = {
                            IconButton(onClick = { viewModel.setPreferEnglish(!state.preferEnglish) }) {
                                Icon(
                                    Icons.Default.Translate,
                                    contentDescription = stringResource(R.string.settings_prefer_english),
                                    tint = if (state.preferEnglish) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    )
                },
                expanded = false,
                onExpandedChange = { },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) { }

            // ── Fixed top: Filter chips (horizontally scrollable) ──
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                // Sort — leftmost
                FilterChip(
                    selected = state.sortByPop,
                    onClick = { viewModel.togglePopSort() },
                    label = { Text(stringResource(if (state.sortByPop) R.string.filter_sort_pop else R.string.filter_sort_time)) },
                )

                Spacer(Modifier.width(6.dp))

                // Install status filter
                for (f in InstallFilter.entries) {
                    val label = when (f) {
                        InstallFilter.ALL -> stringResource(R.string.filter_all)
                        InstallFilter.UPDATABLE -> stringResource(R.string.filter_updatable)
                        InstallFilter.NOT_INSTALLED -> stringResource(R.string.filter_not_installed)
                        InstallFilter.INSTALLED -> stringResource(R.string.filter_installed)
                    }
                    FilterChip(
                        selected = state.installFilter == f,
                        onClick = { viewModel.setInstallFilter(f) },
                        label = { Text(label) },
                    )
                    Spacer(Modifier.width(6.dp))
                }

                Spacer(Modifier.width(6.dp))

                // Platform filter — rightmost
                FilterChip(
                    selected = state.platformFilter == null,
                    onClick = { viewModel.setPlatformFilter(null) },
                    label = { Text(stringResource(R.string.filter_all)) },
                )
                Spacer(Modifier.width(6.dp))
                FilterChip(
                    selected = state.platformFilter == GamePlatform.HMMSIM,
                    onClick = {
                        viewModel.setPlatformFilter(
                            if (state.platformFilter == GamePlatform.HMMSIM) null else GamePlatform.HMMSIM
                        )
                    },
                    label = { Text("H2") },
                )
                Spacer(Modifier.width(6.dp))
                FilterChip(
                    selected = state.platformFilter == GamePlatform.HMMSIM_LEGACY,
                    onClick = {
                        viewModel.setPlatformFilter(
                            if (state.platformFilter == GamePlatform.HMMSIM_LEGACY) null else GamePlatform.HMMSIM_LEGACY
                        )
                    },
                    label = { Text("HL") },
                )
            }

            // ── Scrollable content ─────────────────────────────────
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // Offline banner
                if (state.isOffline) {
                    item(key = "offline", contentType = "banner") {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(12.dp),
                            ) {
                                Icon(
                                    Icons.Default.WifiOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(R.string.offline_banner),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { viewModel.refresh() }) {
                                    Text(stringResource(R.string.btn_reconnect))
                                }
                            }
                        }
                    }
                }

                // Dev notice
                if (!state.devNotice.isNullOrBlank()) {
                    item(key = "notice", contentType = "notice") {
                        DevNoticeCard(notice = state.devNotice!!)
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
                                text = stringResource(if (state.searchQuery.isNotBlank()) R.string.empty_no_match else R.string.empty_no_data),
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

@Composable
private fun DevNoticeCard(notice: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.dev_notice_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = stringResource(if (expanded) R.string.cd_collapse else R.string.cd_expand),
                    )
                }
            }
            AnimatedVisibility(visible = expanded) {
                Text(
                    text = notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}
