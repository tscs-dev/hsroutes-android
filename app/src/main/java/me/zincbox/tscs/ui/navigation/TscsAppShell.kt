package me.zincbox.tscs.ui.navigation

import android.app.Activity
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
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
    BULLETIN(R.string.nav_bulletin, Icons.Default.Newspaper),
    EXPLORE(R.string.nav_explore, Icons.Default.Explore),
    LIBRARY(R.string.nav_library, Icons.Default.Inbox),
    SETTINGS(R.string.nav_settings, Icons.Default.Settings),
}

/** Navigation target within the detail pane (wide mode stack). */
sealed interface DetailTarget {
    data class Pack(val id: String) : DetailTarget
    // Future: data class Uploader(val email: String) : DetailTarget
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
    totalUpdatable: Int,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val detectedGame by gameDetector.detectedGame.collectAsState()
    val adaptiveInfo = currentWindowAdaptiveInfo()
    val isCompact = adaptiveInfo.windowSizeClass.windowWidthSizeClass == WindowWidthSizeClass.COMPACT

    // Shared state across compact/wide
    var selectedDestination by rememberSaveable { mutableStateOf(TopDestination.BULLETIN) }
    var showSyncLog by remember { mutableStateOf(false) }
    var exploreSearchQuery by rememberSaveable { mutableStateOf("") }
    var librarySearchQuery by rememberSaveable { mutableStateOf("") }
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

    val launchGame: () -> Unit = {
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
    }

    if (isCompact) {
        CompactShell(
            selectedDestination = selectedDestination,
            onDestinationChange = { selectedDestination = it },
            adaptiveInfo = adaptiveInfo,
            exploreSearchQuery = exploreSearchQuery,
            onExploreSearchQueryChange = { exploreSearchQuery = it },
            librarySearchQuery = librarySearchQuery,
            onLibrarySearchQueryChange = { librarySearchQuery = it },
            preferEnglish = preferEnglish,
            onToggleEnglish = { scope.launch { prefs.setPreferEnglish(!preferEnglish) } },
            fabContentDesc = fabContentDesc,
            launchGame = launchGame,
            catalogRepository = catalogRepository,
            configurator = configurator,
            onShowSyncLog = { showSyncLog = true },
            totalUpdatable = totalUpdatable,
        )
    } else {
        WideShell(
            selectedDestination = selectedDestination,
            onDestinationChange = { selectedDestination = it },
            adaptiveInfo = adaptiveInfo,
            exploreSearchQuery = exploreSearchQuery,
            onExploreSearchQueryChange = { exploreSearchQuery = it },
            librarySearchQuery = librarySearchQuery,
            onLibrarySearchQueryChange = { librarySearchQuery = it },
            preferEnglish = preferEnglish,
            onToggleEnglish = { scope.launch { prefs.setPreferEnglish(!preferEnglish) } },
            fabContentDesc = fabContentDesc,
            launchGame = launchGame,
            catalogRepository = catalogRepository,
            configurator = configurator,
            onShowSyncLog = { showSyncLog = true },
            totalUpdatable = totalUpdatable,
        )
    }
}

// ── Compact: NavHost with full-screen detail routes ───────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactShell(
    selectedDestination: TopDestination,
    onDestinationChange: (TopDestination) -> Unit,
    adaptiveInfo: androidx.compose.material3.adaptive.WindowAdaptiveInfo,
    exploreSearchQuery: String,
    onExploreSearchQueryChange: (String) -> Unit,
    librarySearchQuery: String,
    onLibrarySearchQueryChange: (String) -> Unit,
    preferEnglish: Boolean,
    onToggleEnglish: () -> Unit,
    fabContentDesc: String,
    launchGame: () -> Unit,
    catalogRepository: CatalogRepository,
    configurator: WebViewConfigurator,
    onShowSyncLog: () -> Unit,
    totalUpdatable: Int,
) {
    val context = LocalContext.current
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = "home",
        enterTransition = { slideInHorizontally(tween(300)) { it } },
        exitTransition = { slideOutHorizontally(tween(300)) { -it / 4 } },
        popEnterTransition = { slideInHorizontally(tween(300)) { -it / 4 } },
        popExitTransition = { slideOutHorizontally(tween(300)) { it } },
    ) {
        composable("home") {
            NavigationSuiteScaffold(
                navigationSuiteItems = {
                    TopDestination.entries.forEach { dest ->
                        item(
                            selected = selectedDestination == dest,
                            onClick = { onDestinationChange(dest) },
                            icon = { Icon(dest.icon, contentDescription = null) },
                            label = { Text(stringResource(dest.labelRes)) },
                        )
                    }
                },
                layoutType = NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(adaptiveInfo),
            ) {
                Scaffold(
                    topBar = {
                        HomeTopBar(
                            selectedDestination = selectedDestination,
                            exploreSearchQuery = exploreSearchQuery,
                            onExploreSearchQueryChange = onExploreSearchQueryChange,
                            librarySearchQuery = librarySearchQuery,
                            onLibrarySearchQueryChange = onLibrarySearchQueryChange,
                            preferEnglish = preferEnglish,
                            onToggleEnglish = onToggleEnglish,
                            totalUpdatable = totalUpdatable,
                            onNavigateToLibrary = { onDestinationChange(TopDestination.LIBRARY) },
                        )
                    },
                    floatingActionButton = {
                        if (selectedDestination != TopDestination.SETTINGS) {
                            FloatingActionButton(onClick = launchGame) {
                                Icon(Icons.Default.RocketLaunch, contentDescription = fabContentDesc)
                            }
                        }
                    },
                ) { innerPadding ->
                    val onPackClick: (String) -> Unit = { id ->
                        navController.navigate("pack/$id")
                    }
                    HomeContent(
                        selectedDestination = selectedDestination,
                        exploreSearchQuery = exploreSearchQuery,
                        librarySearchQuery = librarySearchQuery,
                        onPackClick = onPackClick,
                        catalogRepository = catalogRepository,
                        configurator = configurator,
                        onShowSyncLog = onShowSyncLog,
                        modifier = Modifier.padding(innerPadding),
                    )
                }
            }
        }

        composable(
            route = "pack/{packId}",
            arguments = listOf(navArgument("packId") { type = NavType.StringType }),
        ) { entry ->
            val packId = entry.arguments?.getString("packId") ?: return@composable
            PackDetailPane(
                identifier = packId,
                configurator = configurator,
                onExternalUrl = { url -> openExternalUrl(context, url) },
                onNavigateBack = { navController.popBackStack() },
                onPackClick = { id -> navController.navigate("pack/$id") },
            )
        }

        // Future: composable("uploader/{email}") { ... }
    }
}

// ── Wide: NavigationSuiteScaffold + ListDetailPaneScaffold ────────

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun WideShell(
    selectedDestination: TopDestination,
    onDestinationChange: (TopDestination) -> Unit,
    adaptiveInfo: androidx.compose.material3.adaptive.WindowAdaptiveInfo,
    exploreSearchQuery: String,
    onExploreSearchQueryChange: (String) -> Unit,
    librarySearchQuery: String,
    onLibrarySearchQueryChange: (String) -> Unit,
    preferEnglish: Boolean,
    onToggleEnglish: () -> Unit,
    fabContentDesc: String,
    launchGame: () -> Unit,
    catalogRepository: CatalogRepository,
    configurator: WebViewConfigurator,
    onShowSyncLog: () -> Unit,
    totalUpdatable: Int,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navigator = rememberListDetailPaneScaffoldNavigator<String>()
    val detailStack = remember { emptyList<DetailTarget>().toMutableStateList() }

    val onPackClick: (String) -> Unit = { id ->
        detailStack.clear()
        detailStack.add(DetailTarget.Pack(id))
        scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, id) }
    }

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            TopDestination.entries.forEach { dest ->
                item(
                    selected = selectedDestination == dest,
                    onClick = {
                        if (selectedDestination != dest) {
                            detailStack.clear()
                        }
                        onDestinationChange(dest)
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
                HomeTopBar(
                    selectedDestination = selectedDestination,
                    exploreSearchQuery = exploreSearchQuery,
                    onExploreSearchQueryChange = onExploreSearchQueryChange,
                    librarySearchQuery = librarySearchQuery,
                    onLibrarySearchQueryChange = onLibrarySearchQueryChange,
                    preferEnglish = preferEnglish,
                    onToggleEnglish = onToggleEnglish,
                    totalUpdatable = totalUpdatable,
                    onNavigateToLibrary = { onDestinationChange(TopDestination.LIBRARY) },
                )
            },
            floatingActionButton = {
                if (selectedDestination != TopDestination.SETTINGS) {
                    FloatingActionButton(onClick = launchGame) {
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
                                HomeContent(
                                    selectedDestination = selectedDestination,
                                    exploreSearchQuery = exploreSearchQuery,
                                    librarySearchQuery = librarySearchQuery,
                                    onPackClick = onPackClick,
                                    catalogRepository = catalogRepository,
                                    configurator = configurator,
                                    onShowSyncLog = onShowSyncLog,
                                    modifier = Modifier.padding(innerPadding),
                                )
                            }
                        },
                        detailPane = {
                            AnimatedPane {
                                val target = detailStack.lastOrNull()
                                when (target) {
                                    is DetailTarget.Pack -> PackDetailPane(
                                        identifier = target.id,
                                        configurator = configurator,
                                        onExternalUrl = { url -> openExternalUrl(context, url) },
                                        onPackClick = { id ->
                                            detailStack.clear()
                                            detailStack.add(DetailTarget.Pack(id))
                                            scope.launch {
                                                navigator.navigateTo(
                                                    ListDetailPaneScaffoldRole.Detail, id,
                                                )
                                            }
                                        },
                                        modifier = Modifier.padding(innerPadding),
                                    )
                                    null -> Box(Modifier.fillMaxSize())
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
                        onShowSyncLog = onShowSyncLog,
                        modifier = Modifier.padding(innerPadding),
                    )
                }
            }
        }
    }
}

// ── Shared composables ────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopBar(
    selectedDestination: TopDestination,
    exploreSearchQuery: String,
    onExploreSearchQueryChange: (String) -> Unit,
    librarySearchQuery: String,
    onLibrarySearchQueryChange: (String) -> Unit,
    preferEnglish: Boolean,
    onToggleEnglish: () -> Unit,
    totalUpdatable: Int,
    onNavigateToLibrary: () -> Unit,
) {
    when (selectedDestination) {
        TopDestination.EXPLORE -> TscsTopAppBar(
            searchEnabled = true,
            searchQuery = exploreSearchQuery,
            onSearchQueryChange = onExploreSearchQueryChange,
            searchPlaceholder = stringResource(R.string.search_placeholder),
            actions = {
                IconButton(onClick = onToggleEnglish) {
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
            onSearchQueryChange = onLibrarySearchQueryChange,
            searchPlaceholder = stringResource(R.string.search_placeholder),
        )
        TopDestination.BULLETIN -> TscsTopAppBar(
            title = stringResource(R.string.nav_bulletin),
            actions = {
                if (totalUpdatable > 0) {
                    IconButton(onClick = onNavigateToLibrary) {
                        BadgedBox(
                            badge = {
                                Badge { Text("$totalUpdatable") }
                            },
                        ) {
                            Icon(
                                Icons.Default.Inbox,
                                contentDescription = stringResource(R.string.nav_library),
                            )
                        }
                    }
                }
            },
        )
        TopDestination.SETTINGS -> TscsTopAppBar(
            title = stringResource(R.string.nav_settings),
        )
    }
}

@Composable
private fun HomeContent(
    selectedDestination: TopDestination,
    exploreSearchQuery: String,
    librarySearchQuery: String,
    onPackClick: (String) -> Unit,
    catalogRepository: CatalogRepository,
    configurator: WebViewConfigurator,
    onShowSyncLog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (selectedDestination) {
        TopDestination.EXPLORE -> ExploreScreen(
            searchQuery = exploreSearchQuery,
            onPackClick = onPackClick,
            modifier = modifier,
        )
        TopDestination.LIBRARY -> LibraryScreen(
            searchQuery = librarySearchQuery,
            onPackClick = onPackClick,
            modifier = modifier,
        )
        TopDestination.BULLETIN -> BulletinScreen(
            catalogRepository = catalogRepository,
            configurator = configurator,
            modifier = modifier,
        )
        TopDestination.SETTINGS -> SettingsScreen(
            onShowSyncLog = onShowSyncLog,
            modifier = modifier,
        )
    }
}

private fun openExternalUrl(context: android.content.Context, url: String) {
    try {
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
        context.startActivity(intent)
    } catch (_: Exception) { }
}
