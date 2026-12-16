package me.zincbox.tscs.ui.navigation

import android.app.Activity
import android.content.res.Configuration
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.storage.DetectedGame
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.domain.usecase.LaunchGameUseCase
import me.zincbox.tscs.ui.MainViewModel
import me.zincbox.tscs.ui.PendingAction
import me.zincbox.tscs.ui.bulletin.BulletinScreen
import me.zincbox.tscs.ui.component.SyncLogBottomSheet
import me.zincbox.tscs.ui.component.TscsTopAppBar
import me.zincbox.tscs.ui.detail.PackDetailPane
import me.zincbox.tscs.ui.explore.ExploreScreen
import me.zincbox.tscs.ui.importzip.ImportZipDialog
import me.zincbox.tscs.ui.library.LibraryScreen
import me.zincbox.tscs.ui.settings.CacheManagementScreen
import me.zincbox.tscs.ui.settings.SettingsScreen
import me.zincbox.tscs.ui.theme.OnAppBarTeal
import me.zincbox.tscs.ui.trainswitch.TrainSwitchScreen
import me.zincbox.tscs.ui.uploader.UploaderProfilePane
import org.json.JSONArray

enum class TopDestination(@StringRes val labelRes: Int, val icon: ImageVector) {
    BULLETIN(R.string.nav_bulletin, Icons.Default.Newspaper),
    EXPLORE(R.string.nav_explore, Icons.Default.Explore),
    LIBRARY(R.string.nav_library, Icons.Default.Inbox),
    SETTINGS(R.string.nav_settings, Icons.Default.Settings),
}

data class WebLocaleItem(val code: String, val label: String)

@Composable
fun TscsAppShell(
    gameDetector: GameEnvironmentDetector,
    launchGameUseCase: LaunchGameUseCase,
    catalogRepository: CatalogRepository,
    configurator: WebViewConfigurator,
    logger: AppLogger,
    prefs: AppPreferencesDataSource,
    totalUpdatable: Int,
    mainViewModel: MainViewModel,
    onRequestFullReload: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val detectedGame by gameDetector.detectedGame.collectAsState()
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val catalogState by catalogRepository.state.collectAsState()
    val homepageUrl = catalogState.endpoints.homepage


    // ── Shared state ──────────────────────────────────────────────
    var selectedDestination by rememberSaveable { mutableStateOf(if (homepageUrl.isNullOrBlank()) {
        TopDestination.EXPLORE
    } else {
        TopDestination.BULLETIN
    }) }
    var showSyncLog by remember { mutableStateOf(false) }
    var exploreSearchQuery by rememberSaveable { mutableStateOf("") }
    var librarySearchQuery by rememberSaveable { mutableStateOf("") }
    var exploreSearchActive by rememberSaveable { mutableStateOf(false) }
    var librarySearchActive by rememberSaveable { mutableStateOf(false) }
    val preferEnglish by prefs.preferEnglish.collectAsState(initial = false)
    val onToggleEnglish: () -> Unit = { scope.launch { prefs.setPreferEnglish(!preferEnglish) } }

    // ── Bulletin locale bridge state ──────────────────────────────
    var bulletinLocales by remember { mutableStateOf<List<WebLocaleItem>>(emptyList()) }
    var currentBulletinLocale by remember { mutableStateOf("") }
    var pendingBulletinLocaleChange by remember { mutableStateOf<String?>(null) }

    val onBulletinLocalesReady: (String, String) -> Unit = { localesJson, currentLocale ->
        try {
            val arr = JSONArray(localesJson)
            val parsed = (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                WebLocaleItem(obj.getString("code"), obj.getString("label"))
            }
            bulletinLocales = parsed
            currentBulletinLocale = currentLocale
        } catch (_: Exception) { }
    }

    // ── Train switch busy gate ────────────────────────────────────
    var isTrainSwitchBusy by remember { mutableStateOf(false) }
    var showBusyBlockDialog by remember { mutableStateOf(false) }
    var pendingGatedNavigation: (() -> Unit)? by remember { mutableStateOf(null) }

    fun gatedNavigate(action: () -> Unit) {
        if (isTrainSwitchBusy) {
            pendingGatedNavigation = action
            showBusyBlockDialog = true
        } else {
            action()
        }
    }

    if (showBusyBlockDialog) {
        AlertDialog(
            onDismissRequest = {
                showBusyBlockDialog = false
                pendingGatedNavigation = null
            },
            title = { Text(stringResource(R.string.train_switch_busy_title)) },
            text = { Text(stringResource(R.string.train_switch_busy_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showBusyBlockDialog = false
                    pendingGatedNavigation = null
                }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }

    // ── Import ZIP dialog ─────────────────────────────────────────
    var importZipUri by remember { mutableStateOf<Uri?>(null) }
    if (importZipUri != null) {
        ImportZipDialog(
            uri = importZipUri!!,
            onDismiss = { importZipUri = null },
        )
    }

    // ── PendingAction consumption ─────────────────────────────────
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

    // ── Layout dispatch ───────────────────────────────────────────
    // Compact and wide modes use fundamentally different trees:
    // - Compact: NavHost outermost, NavigationSuiteScaffold only in "home" route
    //   → detail routes cover the bottom nav bar.
    // - Wide: NavigationSuiteScaffold (rail) groups with left pane,
    //   right pane is an independent detail NavHost.
    if (!isLandscape) {
        CompactShell(
            selectedDestination = selectedDestination,
            onDestinationChange = { dest ->
                gatedNavigate {
                    exploreSearchActive = false
                    exploreSearchQuery = ""
                    librarySearchActive = false
                    librarySearchQuery = ""
                    selectedDestination = dest
                }
            },
            adaptiveInfo = adaptiveInfo,
            exploreSearchQuery = exploreSearchQuery,
            onExploreSearchQueryChange = { exploreSearchQuery = it },
            exploreSearchActive = exploreSearchActive,
            onExploreSearchActiveChange = { exploreSearchActive = it },
            librarySearchQuery = librarySearchQuery,
            onLibrarySearchQueryChange = { librarySearchQuery = it },
            librarySearchActive = librarySearchActive,
            onLibrarySearchActiveChange = { librarySearchActive = it },
            preferEnglish = preferEnglish,
            onToggleEnglish = onToggleEnglish,
            bulletinLocales = bulletinLocales,
            currentBulletinLocale = currentBulletinLocale,
            onBulletinLocaleChange = { pendingBulletinLocaleChange = it },
            fabContentDesc = fabContentDesc,
            launchGame = launchGame,
            catalogRepository = catalogRepository,
            configurator = configurator,
            onShowSyncLog = { showSyncLog = true },
            totalUpdatable = totalUpdatable,
            onRequestFullReload = onRequestFullReload,
            onTrainSwitchBusyChanged = { isTrainSwitchBusy = it },
            onImportZip = { uri -> importZipUri = uri },
            mainViewModel = mainViewModel,
            onBulletinLocalesReady = onBulletinLocalesReady,
            pendingBulletinLocaleChange = pendingBulletinLocaleChange,
            onPendingBulletinLocaleChangeConsumed = { pendingBulletinLocaleChange = null },
        )
    } else {
        WideShell(
            selectedDestination = selectedDestination,
            onDestinationChange = { dest ->
                gatedNavigate {
                    exploreSearchActive = false
                    exploreSearchQuery = ""
                    librarySearchActive = false
                    librarySearchQuery = ""
                    selectedDestination = dest
                }
            },
            adaptiveInfo = adaptiveInfo,
            exploreSearchQuery = exploreSearchQuery,
            onExploreSearchQueryChange = { exploreSearchQuery = it },
            exploreSearchActive = exploreSearchActive,
            onExploreSearchActiveChange = { exploreSearchActive = it },
            librarySearchQuery = librarySearchQuery,
            onLibrarySearchQueryChange = { librarySearchQuery = it },
            librarySearchActive = librarySearchActive,
            onLibrarySearchActiveChange = { librarySearchActive = it },
            preferEnglish = preferEnglish,
            onToggleEnglish = onToggleEnglish,
            bulletinLocales = bulletinLocales,
            currentBulletinLocale = currentBulletinLocale,
            onBulletinLocaleChange = { pendingBulletinLocaleChange = it },
            fabContentDesc = fabContentDesc,
            launchGame = launchGame,
            catalogRepository = catalogRepository,
            configurator = configurator,
            onShowSyncLog = { showSyncLog = true },
            totalUpdatable = totalUpdatable,
            onRequestFullReload = onRequestFullReload,
            onTrainSwitchBusyChanged = { isTrainSwitchBusy = it },
            onImportZip = { uri -> importZipUri = uri },
            mainViewModel = mainViewModel,
            onBulletinLocalesReady = onBulletinLocalesReady,
            pendingBulletinLocaleChange = pendingBulletinLocaleChange,
            onPendingBulletinLocaleChangeConsumed = { pendingBulletinLocaleChange = null },
        )
    }
}

// ── Compact: NavHost outermost, NavigationSuiteScaffold in "home" ─

@Composable
private fun CompactShell(
    selectedDestination: TopDestination,
    onDestinationChange: (TopDestination) -> Unit,
    adaptiveInfo: androidx.compose.material3.adaptive.WindowAdaptiveInfo,
    exploreSearchQuery: String,
    onExploreSearchQueryChange: (String) -> Unit,
    exploreSearchActive: Boolean,
    onExploreSearchActiveChange: (Boolean) -> Unit,
    librarySearchQuery: String,
    onLibrarySearchQueryChange: (String) -> Unit,
    librarySearchActive: Boolean,
    onLibrarySearchActiveChange: (Boolean) -> Unit,
    preferEnglish: Boolean,
    onToggleEnglish: () -> Unit,
    bulletinLocales: List<WebLocaleItem>,
    currentBulletinLocale: String,
    onBulletinLocaleChange: (String) -> Unit,
    fabContentDesc: String,
    launchGame: () -> Unit,
    catalogRepository: CatalogRepository,
    configurator: WebViewConfigurator,
    onShowSyncLog: () -> Unit,
    totalUpdatable: Int,
    onRequestFullReload: () -> Unit,
    onTrainSwitchBusyChanged: (Boolean) -> Unit,
    onImportZip: (Uri) -> Unit,
    mainViewModel: MainViewModel,
    onBulletinLocalesReady: (String, String) -> Unit,
    pendingBulletinLocaleChange: String?,
    onPendingBulletinLocaleChangeConsumed: () -> Unit,
) {
    val context = LocalContext.current
    val navController = rememberNavController()

    ConsumePendingAction(mainViewModel, navController, onImportZip)

    // NavHost is the outermost layer so that detail routes replace
    // the entire screen, covering the bottom NavigationBar.
    NavHost(
        navController = navController,
        startDestination = "home",
        enterTransition = { slideInHorizontally(tween(300)) { it } },
        exitTransition = { slideOutHorizontally(tween(300)) { -it / 4 } },
        popEnterTransition = { slideInHorizontally(tween(300)) { -it / 4 } },
        popExitTransition = { slideOutHorizontally(tween(300)) { it } },
    ) {
        composable("home") {
            // Bottom NavigationBar lives inside this route only.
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
                            exploreSearchActive = exploreSearchActive,
                            onExploreSearchActiveChange = onExploreSearchActiveChange,
                            librarySearchQuery = librarySearchQuery,
                            onLibrarySearchQueryChange = onLibrarySearchQueryChange,
                            librarySearchActive = librarySearchActive,
                            onLibrarySearchActiveChange = onLibrarySearchActiveChange,
                            preferEnglish = preferEnglish,
                            onToggleEnglish = onToggleEnglish,
                            bulletinLocales = bulletinLocales,
                            currentBulletinLocale = currentBulletinLocale,
                            onBulletinLocaleChange = onBulletinLocaleChange,
                            totalUpdatable = totalUpdatable,
                            onNavigateToLibrary = { onDestinationChange(TopDestination.LIBRARY) },
                        )
                    },
                    floatingActionButton = {
                        if (selectedDestination == TopDestination.EXPLORE) {
                            FloatingActionButton(onClick = launchGame) {
                                Icon(Icons.Default.Train, contentDescription = fabContentDesc)
                            }
                        }
                    },
                ) { innerPadding ->
                    HomeContent(
                        selectedDestination = selectedDestination,
                        exploreSearchQuery = exploreSearchQuery,
                        librarySearchQuery = librarySearchQuery,
                        onPackClick = { id -> navController.navigate("pack/$id") },
                        catalogRepository = catalogRepository,
                        configurator = configurator,
                        onShowSyncLog = onShowSyncLog,
                        onRequestFullReload = onRequestFullReload,
                        onNavigateToCacheManagement = { navController.navigate("cache_management") },
                        onNavigateToTrainSwitch = { packId -> navController.navigate("train_switch?packId=${packId ?: ""}") },
                        onImportZip = onImportZip,
                        onBulletinLocalesReady = onBulletinLocalesReady,
                        pendingBulletinLocaleChange = pendingBulletinLocaleChange,
                        onPendingBulletinLocaleChangeConsumed = onPendingBulletinLocaleChangeConsumed,
                        modifier = Modifier.padding(innerPadding),
                    )
                }
            }
        }

        // Cache management route — covers bottom nav like detail routes
        composable("cache_management") {
            CacheManagementScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }

        // Train switch route — covers bottom nav like detail routes
        composable(
            route = "train_switch?packId={packId}",
            arguments = listOf(navArgument("packId") { type = NavType.StringType; defaultValue = "" }),
        ) { entry ->
            val packId = entry.arguments?.getString("packId")?.takeIf { it.isNotBlank() }
            TrainSwitchScreen(
                preSelectedRoutePackId = packId,
                onNavigateBack = { navController.popBackStack() },
                onBusyChanged = onTrainSwitchBusyChanged,
                onLaunchGame = launchGame,
            )
        }

        // Detail routes live outside NavigationSuiteScaffold → no bottom nav.
        detailRoutes(
            configurator = configurator,
            onExternalUrl = { url -> openExternalUrl(context, url) },
            onNavigateBack = { navController.popBackStack() },
            onPackClick = { id -> navController.navigate("pack/$id") },
            onUploaderClick = { email -> navController.navigate("uploader/$email") },
            onNavigateToTrainSwitch = { packId -> navController.navigate("train_switch?packId=${packId ?: ""}") },
            onRequestFullReload = onRequestFullReload,
        )
    }
}

// ── Wide: Rail outside Row, content areas equal-width ─────────────

@Composable
private fun WideShell(
    selectedDestination: TopDestination,
    onDestinationChange: (TopDestination) -> Unit,
    adaptiveInfo: androidx.compose.material3.adaptive.WindowAdaptiveInfo,
    exploreSearchQuery: String,
    onExploreSearchQueryChange: (String) -> Unit,
    exploreSearchActive: Boolean,
    onExploreSearchActiveChange: (Boolean) -> Unit,
    librarySearchQuery: String,
    onLibrarySearchQueryChange: (String) -> Unit,
    librarySearchActive: Boolean,
    onLibrarySearchActiveChange: (Boolean) -> Unit,
    preferEnglish: Boolean,
    onToggleEnglish: () -> Unit,
    bulletinLocales: List<WebLocaleItem>,
    currentBulletinLocale: String,
    onBulletinLocaleChange: (String) -> Unit,
    fabContentDesc: String,
    launchGame: () -> Unit,
    catalogRepository: CatalogRepository,
    configurator: WebViewConfigurator,
    onShowSyncLog: () -> Unit,
    totalUpdatable: Int,
    onRequestFullReload: () -> Unit,
    onTrainSwitchBusyChanged: (Boolean) -> Unit,
    onImportZip: (Uri) -> Unit,
    mainViewModel: MainViewModel,
    onBulletinLocalesReady: (String, String) -> Unit,
    pendingBulletinLocaleChange: String?,
    onPendingBulletinLocaleChangeConsumed: () -> Unit,
) {
    val context = LocalContext.current
    val detailNavController = rememberNavController()

    ConsumePendingAction(mainViewModel, detailNavController, onImportZip)

    val onPackClick: (String) -> Unit = { id ->
        detailNavController.navigate("pack/$id") {
            popUpTo("empty") { inclusive = false }
        }
    }

    // Back key: prioritise the detail NavHost when it has history
    val canPopDetail = detailNavController.currentBackStackEntry
        ?.destination?.route != "empty"
    BackHandler(canPopDetail) { detailNavController.popBackStack() }

    // NavigationRail lives outside the Row so it doesn't participate
    // in the weight split — both content areas get exactly 50% of the
    // remaining space after the Rail.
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
        Row(Modifier.fillMaxSize()) {
            // ── Left pane: list with its own AppBar ───────────────
            Scaffold(
                topBar = {
                    HomeTopBar(
                        selectedDestination = selectedDestination,
                        exploreSearchQuery = exploreSearchQuery,
                        onExploreSearchQueryChange = onExploreSearchQueryChange,
                        exploreSearchActive = exploreSearchActive,
                        onExploreSearchActiveChange = onExploreSearchActiveChange,
                        librarySearchQuery = librarySearchQuery,
                        onLibrarySearchQueryChange = onLibrarySearchQueryChange,
                        librarySearchActive = librarySearchActive,
                        onLibrarySearchActiveChange = onLibrarySearchActiveChange,
                        preferEnglish = preferEnglish,
                        onToggleEnglish = onToggleEnglish,
                        bulletinLocales = bulletinLocales,
                        currentBulletinLocale = currentBulletinLocale,
                        onBulletinLocaleChange = onBulletinLocaleChange,
                        totalUpdatable = totalUpdatable,
                        onNavigateToLibrary = { onDestinationChange(TopDestination.LIBRARY) },
                    )
                },
                floatingActionButton = {
                    if (selectedDestination == TopDestination.EXPLORE) {
                        FloatingActionButton(onClick = launchGame) {
                            Icon(Icons.Default.Train, contentDescription = fabContentDesc)
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            ) { innerPadding ->
                HomeContent(
                    selectedDestination = selectedDestination,
                    exploreSearchQuery = exploreSearchQuery,
                    librarySearchQuery = librarySearchQuery,
                    onPackClick = onPackClick,
                    catalogRepository = catalogRepository,
                    configurator = configurator,
                    onShowSyncLog = onShowSyncLog,
                    onRequestFullReload = onRequestFullReload,
                    onNavigateToCacheManagement = {
                        detailNavController.navigate("cache_management") {
                            popUpTo("empty") { inclusive = false }
                        }
                    },
                    onNavigateToTrainSwitch = { packId ->
                        detailNavController.navigate("train_switch?packId=${packId ?: ""}") {
                            popUpTo("empty") { inclusive = false }
                        }
                    },
                    onImportZip = onImportZip,
                    onBulletinLocalesReady = onBulletinLocalesReady,
                    pendingBulletinLocaleChange = pendingBulletinLocaleChange,
                    onPendingBulletinLocaleChangeConsumed = onPendingBulletinLocaleChangeConsumed,
                    modifier = Modifier.padding(innerPadding),
                )
            }

            VerticalDivider(Modifier.fillMaxHeight())

            // ── Right pane: detail NavHost ─────────────────────────
            Box(Modifier.weight(1f)) {
                NavHost(
                    navController = detailNavController,
                    startDestination = "empty",
                    enterTransition = { slideInHorizontally(tween(300)) { it } },
                    exitTransition = { slideOutHorizontally(tween(300)) { -it / 4 } },
                    popEnterTransition = { slideInHorizontally(tween(300)) { -it / 4 } },
                    popExitTransition = { slideOutHorizontally(tween(300)) { it } },
                ) {
                    composable("empty") { EmptyDetailPlaceholder() }
                    composable("cache_management") {
                        CacheManagementScreen(
                            onNavigateBack = { detailNavController.popBackStack() },
                        )
                    }
                    composable(
                        route = "train_switch?packId={packId}",
                        arguments = listOf(navArgument("packId") { type = NavType.StringType; defaultValue = "" }),
                    ) { entry ->
                        val packId = entry.arguments?.getString("packId")?.takeIf { it.isNotBlank() }
                        TrainSwitchScreen(
                            preSelectedRoutePackId = packId,
                            onNavigateBack = { detailNavController.popBackStack() },
                            onBusyChanged = onTrainSwitchBusyChanged,
                            onLaunchGame = launchGame,
                        )
                    }
                    detailRoutes(
                        configurator = configurator,
                        onExternalUrl = { url -> openExternalUrl(context, url) },
                        onNavigateBack = { detailNavController.popBackStack() },
                        onPackClick = { id -> detailNavController.navigate("pack/$id") },
                        onUploaderClick = { email -> detailNavController.navigate("uploader/$email") },
                        onNavigateToTrainSwitch = { packId ->
                            detailNavController.navigate("train_switch?packId=${packId ?: ""}") {
                                popUpTo("empty") { inclusive = false }
                            }
                        },
                        onRequestFullReload = onRequestFullReload,
                    )
                }
            }
        }
    }
}

// ── Shared detail route definitions ───────────────────────────────

private fun NavGraphBuilder.detailRoutes(
    configurator: WebViewConfigurator,
    onExternalUrl: (String) -> Unit,
    onNavigateBack: () -> Unit,
    onPackClick: (String) -> Unit,
    onUploaderClick: (String) -> Unit,
    onNavigateToTrainSwitch: (String?) -> Unit,
    onRequestFullReload: () -> Unit = {},
) {
    composable(
        route = "pack/{packId}",
        arguments = listOf(navArgument("packId") { type = NavType.StringType }),
    ) { entry ->
        val packId = entry.arguments?.getString("packId") ?: return@composable
        PackDetailPane(
            identifier = packId,
            configurator = configurator,
            onExternalUrl = onExternalUrl,
            onNavigateBack = onNavigateBack,
            onPackClick = onPackClick,
            onUploaderClick = onUploaderClick,
            onNavigateToTrainSwitch = { onNavigateToTrainSwitch(packId) },
            onRequestFullReload = onRequestFullReload
        )
    }
    composable(
        route = "uploader/{email}",
        arguments = listOf(navArgument("email") { type = NavType.StringType }),
    ) { entry ->
        val email = entry.arguments?.getString("email") ?: return@composable
        UploaderProfilePane(
            email = email,
            configurator = configurator,
            onExternalUrl = onExternalUrl,
            onNavigateBack = onNavigateBack,
            onPackClick = onPackClick,
        )
    }
}

// ── Empty detail placeholder ──────────────────────────────────────

@Composable
private fun EmptyDetailPlaceholder() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Default.TouchApp,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.placeholder_select_pack),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            )
        }
    }
}

// ── Shared composables ────────────────────────────────────────────

@Composable
private fun HomeTopBar(
    selectedDestination: TopDestination,
    exploreSearchQuery: String,
    onExploreSearchQueryChange: (String) -> Unit,
    exploreSearchActive: Boolean,
    onExploreSearchActiveChange: (Boolean) -> Unit,
    librarySearchQuery: String,
    onLibrarySearchQueryChange: (String) -> Unit,
    librarySearchActive: Boolean,
    onLibrarySearchActiveChange: (Boolean) -> Unit,
    preferEnglish: Boolean,
    onToggleEnglish: () -> Unit,
    bulletinLocales: List<WebLocaleItem>,
    currentBulletinLocale: String,
    onBulletinLocaleChange: (String) -> Unit,
    totalUpdatable: Int,
    onNavigateToLibrary: () -> Unit,
) {
    val appName = stringResource(R.string.app_name)
    val appNameExtension = stringResource(R.string.app_name_extension)
    val appTitleContent: @Composable () -> Unit = {
        Row {
            Text(
                appName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.alignByBaseline(),
            )
            if (appNameExtension.isNotBlank()) {
                Spacer(Modifier.width(6.dp))
                Text(
                    appNameExtension,
                    style = MaterialTheme.typography.titleSmall,
                    color = OnAppBarTeal.copy(alpha = 0.7f),
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
    }
    when (selectedDestination) {
        TopDestination.EXPLORE -> TscsTopAppBar(
            titleContent = appTitleContent,
            searchable = true,
            isSearchActive = exploreSearchActive,
            onSearchActiveChange = onExploreSearchActiveChange,
            searchQuery = exploreSearchQuery,
            onSearchQueryChange = onExploreSearchQueryChange,
            searchPlaceholder = stringResource(R.string.search_placeholder),
            actions = {
                IconButton(onClick = onToggleEnglish) {
                    Icon(
                        Icons.Default.Translate,
                        contentDescription = stringResource(R.string.settings_prefer_english),
                        tint = OnAppBarTeal.copy(alpha = if (preferEnglish) 1f else 0.5f),
                    )
                }
            },
        )
        TopDestination.LIBRARY -> TscsTopAppBar(
            titleContent = appTitleContent,
            searchable = true,
            isSearchActive = librarySearchActive,
            onSearchActiveChange = onLibrarySearchActiveChange,
            searchQuery = librarySearchQuery,
            onSearchQueryChange = onLibrarySearchQueryChange,
            searchPlaceholder = stringResource(R.string.search_placeholder),
        )
        TopDestination.BULLETIN -> TscsTopAppBar(
            titleContent = appTitleContent,
            actions = {
                if (bulletinLocales.isNotEmpty()) {
                    BulletinLocaleDropdown(
                        locales = bulletinLocales,
                        currentLocale = currentBulletinLocale,
                        onLocaleChange = onBulletinLocaleChange,
                    )
                }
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
            titleContent = appTitleContent,
        )
    }
}

@Composable
private fun BulletinLocaleDropdown(
    locales: List<WebLocaleItem>,
    currentLocale: String,
    onLocaleChange: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                Icons.Default.Language,
                contentDescription = "Change language",
                tint = OnAppBarTeal,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            locales.forEach { locale ->
                DropdownMenuItem(
                    text = { Text(locale.label) },
                    onClick = {
                        expanded = false
                        onLocaleChange(locale.code)
                    },
                    leadingIcon = {
                        if (locale.code == currentLocale) {
                            Icon(Icons.Default.Check, contentDescription = null)
                        } else {
                            Spacer(Modifier.size(24.dp))
                        }
                    },
                )
            }
        }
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
    onRequestFullReload: () -> Unit,
    onNavigateToCacheManagement: () -> Unit,
    onNavigateToTrainSwitch: (String?) -> Unit,
    onImportZip: (Uri) -> Unit,
    modifier: Modifier = Modifier,
    onBulletinLocalesReady: (String, String) -> Unit = { _, _ -> },
    pendingBulletinLocaleChange: String? = null,
    onPendingBulletinLocaleChangeConsumed: () -> Unit = {},
) {
    when (selectedDestination) {
        TopDestination.EXPLORE -> ExploreScreen(
            searchQuery = exploreSearchQuery,
            onPackClick = onPackClick,
            onRequestFullReload = onRequestFullReload,
            modifier = modifier,
        )
        TopDestination.LIBRARY -> LibraryScreen(
            searchQuery = librarySearchQuery,
            onPackClick = onPackClick,
            onNavigateToTrainSwitch = { onNavigateToTrainSwitch(null) },
            onImportZip = onImportZip,
            modifier = modifier,
        )
        TopDestination.BULLETIN -> BulletinScreen(
            catalogRepository = catalogRepository,
            configurator = configurator,
            modifier = modifier,
            onLocalesReady = onBulletinLocalesReady,
            pendingLocaleChange = pendingBulletinLocaleChange,
            onPendingLocaleChangeConsumed = onPendingBulletinLocaleChangeConsumed,
        )
        TopDestination.SETTINGS -> SettingsScreen(
            onShowSyncLog = onShowSyncLog,
            onRequestFullReload = onRequestFullReload,
            onNavigateToCacheManagement = onNavigateToCacheManagement,
            modifier = modifier,
        )
    }
}

/** Consumes [PendingAction] from [MainViewModel] and dispatches navigation or dialog. */
@Composable
private fun ConsumePendingAction(
    mainViewModel: MainViewModel,
    navController: NavHostController,
    onImportZip: (Uri) -> Unit,
) {
    val action by mainViewModel.pendingAction.collectAsState()
    LaunchedEffect(action) {
        when (val a = action) {
            is PendingAction.OpenPack -> {
                navController.navigate("pack/${a.packId}")
                mainViewModel.consumeAction()
            }
            is PendingAction.ImportZip -> {
                onImportZip(a.uri)
                mainViewModel.consumeAction()
            }
            null -> { }
        }
    }
}

private fun openExternalUrl(context: android.content.Context, url: String) {
    try {
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, url.toUri())
        context.startActivity(intent)
    } catch (_: Exception) { }
}
