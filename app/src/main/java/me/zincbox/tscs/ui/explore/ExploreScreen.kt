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
import androidx.compose.material.icons.filled.Sync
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.ui.component.PackCard
import me.zincbox.tscs.ui.component.SyncLogBottomSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(
    logger: AppLogger,
    onPackClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExploreViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    var showSyncLog by rememberSaveable { mutableStateOf(false) }
    var searchActive by rememberSaveable { mutableStateOf(false) }

    if (showSyncLog) {
        SyncLogBottomSheet(logger = logger, onDismiss = { showSyncLog = false })
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = { viewModel.refresh() },
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // Search bar
            item(key = "search") {
                SearchBar(
                    inputField = {
                        SearchBarDefaults.InputField(
                            query = state.searchQuery,
                            onQueryChange = viewModel::setSearchQuery,
                            onSearch = { searchActive = false },
                            expanded = false,
                            onExpandedChange = { },
                            placeholder = { Text("搜索线路包...") },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            trailingIcon = {
                                IconButton(onClick = { showSyncLog = true }) {
                                    Icon(Icons.Default.Sync, contentDescription = "同步日志")
                                }
                            },
                        )
                    },
                    expanded = false,
                    onExpandedChange = { },
                    modifier = Modifier.fillMaxWidth(),
                ) { }
            }

            // Offline banner
            if (state.isOffline) {
                item(key = "offline") {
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
                                "离线模式 — 显示的是上次同步的缓存数据",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { viewModel.refresh() }) {
                                Text("重新连接")
                            }
                        }
                    }
                }
            }

            // Filter chips
            item(key = "filters") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    // Platform filter
                    FilterChip(
                        selected = state.platformFilter == null,
                        onClick = { viewModel.setPlatformFilter(null) },
                        label = { Text("全部") },
                    )
                    FilterChip(
                        selected = state.platformFilter == GamePlatform.HMMSIM,
                        onClick = {
                            viewModel.setPlatformFilter(
                                if (state.platformFilter == GamePlatform.HMMSIM) null else GamePlatform.HMMSIM
                            )
                        },
                        label = { Text("H2") },
                    )
                    FilterChip(
                        selected = state.platformFilter == GamePlatform.HMMSIM_LEGACY,
                        onClick = {
                            viewModel.setPlatformFilter(
                                if (state.platformFilter == GamePlatform.HMMSIM_LEGACY) null else GamePlatform.HMMSIM_LEGACY
                            )
                        },
                        label = { Text("HL") },
                    )

                    Spacer(Modifier.width(4.dp))

                    // Sort
                    FilterChip(
                        selected = state.sortByPop,
                        onClick = { /* toggle handled by prefs */ },
                        label = { Text(if (state.sortByPop) "按热度" else "按时间") },
                    )

                    Spacer(Modifier.width(4.dp))

                    // Install status filter
                    for (f in InstallFilter.entries) {
                        val label = when (f) {
                            InstallFilter.ALL -> "全部"
                            InstallFilter.UPDATABLE -> "可更新"
                            InstallFilter.NOT_INSTALLED -> "未安装"
                            InstallFilter.INSTALLED -> "已安装"
                        }
                        FilterChip(
                            selected = state.installFilter == f,
                            onClick = { viewModel.setInstallFilter(f) },
                            label = { Text(label) },
                        )
                    }
                }
            }

            // Dev notice
            if (!state.devNotice.isNullOrBlank()) {
                item(key = "notice") {
                    DevNoticeCard(notice = state.devNotice!!)
                }
            }

            // Pack list
            items(
                items = state.filteredPacks,
                key = { it.catalog.identifier },
            ) { pack ->
                PackCard(
                    pack = pack,
                    effectivePlatform = state.effectivePlatform,
                    preferEnglish = state.preferEnglish,
                    onClick = { onPackClick(pack.catalog.identifier) },
                )
            }

            if (state.filteredPacks.isEmpty()) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (state.searchQuery.isNotBlank()) "未找到匹配的线路包"
                            else "暂无线路包数据",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                    text = "源公告",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "收起" else "展开",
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
