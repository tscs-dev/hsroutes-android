package me.zincbox.tscs.ui.navigation

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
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
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.window.core.layout.WindowWidthSizeClass
import kotlinx.coroutines.launch
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.storage.DetectedGame
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.domain.usecase.LaunchGameUseCase
import me.zincbox.tscs.ui.bulletin.BulletinScreen
import me.zincbox.tscs.ui.component.SyncLogBottomSheet
import me.zincbox.tscs.ui.component.TscsTopAppBar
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun TscsAppShell(
    gameDetector: GameEnvironmentDetector,
    launchGameUseCase: LaunchGameUseCase,
    catalogRepository: CatalogRepository,
    configurator: WebViewConfigurator,
    logger: AppLogger,
    prefs: AppPreferencesDataSource,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val detectedGame by gameDetector.detectedGame.collectAsState()
    val adaptiveInfo = currentWindowAdaptiveInfo()
    val isCompact = adaptiveInfo.windowSizeClass.windowWidthSizeClass == WindowWidthSizeClass.COMPACT

    var selectedDestination by rememberSaveable { mutableStateOf(TopDestination.EXPLORE) }
    var selectedPackId by remember { mutableStateOf<String?>(null) }
    var showSyncLog by remember { mutableStateOf(false) }

    val navigator = rememberListDetailPaneScaffoldNavigator<String>()

    // Per-tab search state
    var exploreSearchQuery by rememberSaveable { mutableStateOf("") }
    var librarySearchQuery by rememberSaveable { mutableStateOf("") }
    // English toggle — backed by DataStore
    val preferEnglish by prefs.preferEnglish.collectAsState(initial = false)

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

    val onPackClick: (String) -> Unit = { id ->
        selectedPackId = id
        scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, id) }
    }

    // Handle system back for the navigator
    BackHandler(navigator.canNavigateBack()) {
        scope.launch {
            navigator.navigateBack()
            if (!navigator.canNavigateBack()) selectedPackId = null
        }
    }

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
            topBar = {
                when (selectedDestination) {
                    TopDestination.EXPLORE -> TscsTopAppBar(
                        searchEnabled = true,
                        searchQuery = exploreSearchQuery,
                        onSearchQueryChange = { exploreSearchQuery = it },
                        searchPlaceholder = stringResource(R.string.search_placeholder),
                        actions = {
                            IconButton(onClick = {
                                scope.launch { prefs.setPreferEnglish(!preferEnglish) }
                            }) {
                                Icon(
                                    Icons.Default.Translate,
                                    contentDescription = stringResource(R.string.settings_prefer_english),
                                    tint = if (preferEnglish) MaterialTheme.colorScheme.inversePrimary
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                )
                            }
                        },
                    )
                    TopDestination.LIBRARY -> TscsTopAppBar(
                        searchEnabled = true,
                        searchQuery = librarySearchQuery,
                        onSearchQueryChange = { librarySearchQuery = it },
                        searchPlaceholder = stringResource(R.string.search_placeholder),
                    )
                    TopDestination.BULLETIN -> TscsTopAppBar(
                        title = stringResource(R.string.nav_bulletin),
                    )
                    TopDestination.SETTINGS -> TscsTopAppBar(
                        title = stringResource(R.string.nav_settings),
                    )
                }
            },
            floatingActionButton = {
                if (selectedDestination == TopDestination.EXPLORE) {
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
                        Icon(Icons.Default.RocketLaunch, contentDescription = fabContentDesc)
                    }
                }
            },
        ) { innerPadding ->
            when (selectedDestination) {
                TopDestination.EXPLORE, TopDestination.LIBRARY -> {
                    ListDetailPaneScaffold(
                        directive = navigator.scaffoldDirective,
                        value = navigator.scaffoldValue,
                        listPane = {
                            AnimatedPane {
                                when (selectedDestination) {
                                    TopDestination.EXPLORE -> ExploreScreen(
                                        searchQuery = exploreSearchQuery,
                                        onPackClick = onPackClick,
                                        modifier = Modifier.padding(innerPadding),
                                    )
                                    TopDestination.LIBRARY -> LibraryScreen(
                                        searchQuery = librarySearchQuery,
                                        onPackClick = onPackClick,
                                        modifier = Modifier.padding(innerPadding),
                                    )
                                    else -> {}
                                }
                            }
                        },
                        detailPane = {
                            AnimatedPane {
                                val packId = navigator.currentDestination?.contentKey
                                if (packId != null) {
                                    PackDetailPane(
                                        identifier = packId,
                                        configurator = configurator,
                                        onExternalUrl = { url -> openExternalUrl(context, url) },
                                        onNavigateBack = if (isCompact) ({
                                            scope.launch { navigator.navigateBack() }
                                            selectedPackId = null
                                        }) else null,
                                        modifier = Modifier.padding(innerPadding),
                                    )
                                } else {
                                    Box(Modifier.fillMaxSize())
                                }
                            }
                        },
                    )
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

private fun openExternalUrl(context: android.content.Context, url: String) {
    try {
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
        context.startActivity(intent)
    } catch (_: Exception) { }
}
