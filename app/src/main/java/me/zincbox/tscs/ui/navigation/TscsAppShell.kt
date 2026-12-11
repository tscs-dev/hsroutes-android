package me.zincbox.tscs.ui.navigation

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.window.core.layout.WindowWidthSizeClass
import kotlinx.coroutines.launch
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.storage.DetectedGame
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.domain.usecase.LaunchGameUseCase
import me.zincbox.tscs.ui.bulletin.BulletinScreen
import me.zincbox.tscs.ui.component.SyncLogBottomSheet
import me.zincbox.tscs.ui.detail.PackDetailPane
import me.zincbox.tscs.ui.explore.ExploreScreen
import me.zincbox.tscs.ui.library.LibraryScreen
import me.zincbox.tscs.ui.settings.SettingsScreen

enum class TopDestination(@StringRes val labelRes: Int, val icon: ImageVector) {
    EXPLORE(R.string.nav_explore, Icons.Default.Explore),
    LIBRARY(R.string.nav_library, Icons.Default.Inbox),
    BULLETIN(R.string.nav_bulletin, Icons.Default.Newspaper),
    SETTINGS(R.string.nav_settings, Icons.Default.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TscsAppShell(
    gameDetector: GameEnvironmentDetector,
    launchGameUseCase: LaunchGameUseCase,
    catalogRepository: CatalogRepository,
    configurator: WebViewConfigurator,
    logger: AppLogger,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val detectedGame by gameDetector.detectedGame.collectAsState()
    val adaptiveInfo = currentWindowAdaptiveInfo()
    val isCompact = adaptiveInfo.windowSizeClass.windowWidthSizeClass == WindowWidthSizeClass.COMPACT

    var selectedDestination by rememberSaveable { mutableStateOf(TopDestination.EXPLORE) }
    var selectedPackId by remember { mutableStateOf<String?>(null) }
    var showSyncLog by remember { mutableStateOf(false) }

    if (showSyncLog) {
        SyncLogBottomSheet(logger = logger, onDismiss = { showSyncLog = false })
    }

    val noGameMsg = stringResource(R.string.toast_no_game_installed)
    val fabContentDesc = when (detectedGame) {
        DetectedGame.HMMSIM2 -> stringResource(R.string.fab_launch_hmmsim2)
        DetectedGame.HMMSIM_LEGACY -> stringResource(R.string.fab_launch_hmmsim_legacy)
        DetectedGame.HMMSIM1 -> stringResource(R.string.fab_launch_hmmsim1)
        DetectedGame.NONE -> stringResource(R.string.fab_launch_game)
    }

    // ── Compact full-screen detail ─────────────────────────────────
    if (isCompact && selectedPackId != null) {
        BackHandler { selectedPackId = null }
        Scaffold { innerPadding ->
            PackDetailPane(
                identifier = selectedPackId!!,
                configurator = configurator,
                onExternalUrl = { url -> openExternalUrl(context, url) },
                modifier = Modifier.padding(innerPadding),
            )
        }
        return
    }

    // ── Normal scaffold with navigation ────────────────────────────
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            TopDestination.entries.forEach { dest ->
                item(
                    selected = selectedDestination == dest,
                    onClick = {
                        if (selectedDestination != dest) {
                            selectedPackId = null
                        }
                        selectedDestination = dest
                    },
                    icon = { Icon(dest.icon, contentDescription = null) },
                    label = { Text(stringResource(dest.labelRes)) },
                )
            }
        },
        layoutType = NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(adaptiveInfo),
    ) {
        Scaffold(
            floatingActionButton = {
                if (selectedDestination in setOf(TopDestination.EXPLORE, TopDestination.LIBRARY)) {
                    FloatingActionButton(
                        onClick = {
                            if (detectedGame == DetectedGame.NONE) {
                                Toast.makeText(context, noGameMsg, Toast.LENGTH_SHORT).show()
                            } else {
                                scope.launch {
                                    val activity = context as? Activity ?: return@launch
                                    when (val result = launchGameUseCase.launch(activity)) {
                                        is LaunchGameUseCase.Result.Launched -> { }
                                        is LaunchGameUseCase.Result.NoGameInstalled ->
                                            Toast.makeText(context, noGameMsg, Toast.LENGTH_SHORT).show()
                                        is LaunchGameUseCase.Result.LaunchFailed ->
                                            Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = fabContentDesc)
                    }
                }
            },
        ) { innerPadding ->
            when (selectedDestination) {
                TopDestination.EXPLORE -> {
                    if (!isCompact && selectedPackId != null) {
                        DualPaneLayout(
                            listContent = {
                                ExploreScreen(
                                    onPackClick = { selectedPackId = it },
                                    modifier = Modifier.padding(innerPadding),
                                )
                            },
                            detailContent = {
                                PackDetailPane(
                                    identifier = selectedPackId!!,
                                    configurator = configurator,
                                    onExternalUrl = { url -> openExternalUrl(context, url) },
                                )
                            },
                        )
                    } else {
                        ExploreScreen(
                            onPackClick = { selectedPackId = it },
                            modifier = Modifier.padding(innerPadding),
                        )
                    }
                }
                TopDestination.LIBRARY -> {
                    if (!isCompact && selectedPackId != null) {
                        DualPaneLayout(
                            listContent = {
                                LibraryScreen(
                                    onPackClick = { selectedPackId = it },
                                    modifier = Modifier.padding(innerPadding),
                                )
                            },
                            detailContent = {
                                PackDetailPane(
                                    identifier = selectedPackId!!,
                                    configurator = configurator,
                                    onExternalUrl = { url -> openExternalUrl(context, url) },
                                )
                            },
                        )
                    } else {
                        LibraryScreen(
                            onPackClick = { selectedPackId = it },
                            modifier = Modifier.padding(innerPadding),
                        )
                    }
                }
                TopDestination.BULLETIN -> {
                    BulletinScreen(
                        catalogRepository = catalogRepository,
                        configurator = configurator,
                        modifier = Modifier.padding(innerPadding),
                    )
                }
                TopDestination.SETTINGS -> {
                    SettingsScreen(
                        onShowSyncLog = { showSyncLog = true },
                        modifier = Modifier.padding(innerPadding),
                    )
                }
            }
        }
    }
}

@Composable
private fun DualPaneLayout(
    listContent: @Composable () -> Unit,
    detailContent: @Composable () -> Unit,
) {
    Row(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(0.4f)) { listContent() }
        Box(modifier = Modifier.weight(0.6f)) { detailContent() }
    }
}

private fun openExternalUrl(context: android.content.Context, url: String) {
    try {
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
        context.startActivity(intent)
    } catch (_: Exception) { }
}
