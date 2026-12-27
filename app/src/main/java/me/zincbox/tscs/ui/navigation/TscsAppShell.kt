package me.zincbox.tscs.ui.navigation

import android.app.Activity
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.normalizeExternalUrl
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.storage.DetectedGame
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.domain.usecase.LaunchGameUseCase
import me.zincbox.tscs.ui.MainViewModel
import me.zincbox.tscs.ui.PendingAction
import me.zincbox.tscs.ui.bulletin.BulletinScreen
import me.zincbox.tscs.ui.component.TscsTopAppBar
import me.zincbox.tscs.ui.detail.PackDetailScreen
import me.zincbox.tscs.ui.explore.ExploreScreen
import me.zincbox.tscs.ui.importzip.ImportZipDialog
import me.zincbox.tscs.ui.importzip.ImportZipViewModel
import me.zincbox.tscs.ui.library.LibraryScreen
import me.zincbox.tscs.ui.settings.CacheManagementScreen
import me.zincbox.tscs.ui.settings.OpenSourceLicensesScreen
import me.zincbox.tscs.ui.settings.SettingsScreen
import me.zincbox.tscs.ui.theme.OnAppBarTeal
import me.zincbox.tscs.ui.trainswitch.TrainSwitchScreen
import me.zincbox.tscs.ui.uploader.UploaderProfileScreen
import org.json.JSONArray

enum class TopDestination(@StringRes val labelRes: Int, val icon: ImageVector) {
    BULLETIN(R.string.shell_nav_bulletin, Icons.Default.Newspaper),
    EXPLORE(R.string.shell_nav_explore, Icons.Default.Explore),
    LIBRARY(R.string.shell_nav_library, Icons.Default.Inbox),
    SETTINGS(R.string.shell_nav_settings, Icons.Default.Settings),
}

data class WebLocaleItem(val code: String, val label: String)

private object Routes {
    const val HOME = "home"
    const val EMPTY = "empty"
    const val TRAIN_SWITCH = "train_switch?packId={packId}"
    const val PACK_DETAIL = "pack/{packId}"
    const val UPLOADER = "uploader/{email}"
    const val CACHE_MANAGEMENT = "cache_management"
    const val OSS_LICENSES = "oss_licenses"

    fun trainSwitch(packId: String? = null) = "train_switch?packId=${Uri.encode(packId.orEmpty())}"
    fun packDetail(packId: String) = "pack/${Uri.encode(packId)}"
    fun uploader(email: String) = "uploader/${Uri.encode(email)}"
}

@Stable
private class SearchState(
    queryState: MutableState<String>,
    activeState: MutableState<Boolean>,
) {
    var query by queryState
    var active by activeState

    fun clear() {
        active = false
        query = ""
    }
}

@Composable
private fun rememberSearchState(): SearchState {
    val query = rememberSaveable { mutableStateOf("") }
    val active = rememberSaveable { mutableStateOf(false) }
    return remember(query, active) { SearchState(query, active) }
}

@Stable
private class BulletinLocaleState {
    var locales by mutableStateOf<List<WebLocaleItem>>(emptyList())
    var currentLocale by mutableStateOf("")
    var pendingChange by mutableStateOf<String?>(null)

    fun onLocalesReady(localesJson: String, current: String) {
        try {
            val arr = JSONArray(localesJson)
            locales = (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                WebLocaleItem(obj.getString("code"), obj.getString("label"))
            }
            currentLocale = current
        } catch (_: Exception) { }
    }
}

@Stable
private data class ShellState(
    val selectedDestination: TopDestination,
    val onDestinationChange: (TopDestination) -> Unit,
    val adaptiveInfo: WindowAdaptiveInfo,
    val exploreSearch: SearchState,
    val librarySearch: SearchState,
    val preferEnglish: Boolean,
    val onToggleEnglish: () -> Unit,
    val bulletinLocaleState: BulletinLocaleState,
    val fabContentDesc: String,
    val launchGame: () -> Unit,
    val catalogRepository: CatalogRepository,
    val configurator: WebViewConfigurator,
    val totalUpdatable: Int,
    val onRequestFullReload: () -> Unit,
    val onTrainSwitchBusyChanged: (Boolean) -> Unit,
    val onBlockIfTrainSwitchBusy: () -> Boolean,
    val onForceCancelTrainSwitch: () -> Boolean,
    val onRegisterTrainSwitchCancel: ((() -> Unit)?) -> Unit,
    val onImportZip: (Uri) -> Unit,
    val mainViewModel: MainViewModel,
)

@Composable
fun TscsAppShell(
    gameDetector: GameEnvironmentDetector,
    launchGameUseCase: LaunchGameUseCase,
    catalogRepository: CatalogRepository,
    configurator: WebViewConfigurator,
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

    // ── Shared state ──────────────────────────────────────────────
    var selectedDestination by rememberSaveable {
        val homepageUrl = catalogRepository.state.value.endpoints.homepage
        mutableStateOf(
            if (homepageUrl.isNullOrBlank()) TopDestination.EXPLORE else TopDestination.BULLETIN
        )
    }
    val exploreSearch = rememberSearchState()
    val librarySearch = rememberSearchState()
    val preferEnglish by prefs.preferEnglish.collectAsState(initial = false)
    val bulletinLocaleState = remember { BulletinLocaleState() }

    // ── Train switch busy gate ────────────────────────────────────
    val isTrainSwitchBusy = remember { mutableStateOf(false) }
    var showBusyBlockDialog by remember { mutableStateOf(false) }
    val trainSwitchCancelHandler = remember { mutableStateOf<(() -> Unit)?>(null) }
    val onRegisterTrainSwitchCancel: ((() -> Unit)?) -> Unit = remember {
        { handler -> trainSwitchCancelHandler.value = handler }
    }
    val onForceCancelTrainSwitch: () -> Boolean = remember {
        {
            val wasBusy = isTrainSwitchBusy.value
            trainSwitchCancelHandler.value?.invoke()
            trainSwitchCancelHandler.value = null
            if (wasBusy) {
                isTrainSwitchBusy.value = false
                showBusyBlockDialog = false
            }
            wasBusy
        }
    }
    val onBlockIfTrainSwitchBusy: () -> Boolean = remember {
        {
            if (isTrainSwitchBusy.value) {
                showBusyBlockDialog = true
                true
            } else {
                false
            }
        }
    }
    val guardedRequestFullReload: () -> Unit = remember(onRequestFullReload) {
        {
            if (!onBlockIfTrainSwitchBusy()) {
                onRequestFullReload()
            }
        }
    }

    if (showBusyBlockDialog) {
        AlertDialog(
            onDismissRequest = { showBusyBlockDialog = false },
            title = { Text(stringResource(R.string.train_switch_dialog_busy_title)) },
            text = { Text(stringResource(R.string.train_switch_dialog_busy_message)) },
            confirmButton = {
                TextButton(onClick = { showBusyBlockDialog = false }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }

    // ── Import ZIP ────────────────────────────────────────────────
    val importZipViewModel: ImportZipViewModel = hiltViewModel()
    val importZipState by importZipViewModel.state.collectAsState()

    val noGameMsg = stringResource(R.string.shell_toast_no_game_installed)
    val fabContentDesc = when (detectedGame) {
        DetectedGame.HMMSIM2 -> stringResource(R.string.shell_fab_launch_hmmsim2)
        DetectedGame.HMMSIM_LEGACY -> stringResource(R.string.shell_fab_launch_hmmsim_legacy)
        DetectedGame.HMMSIM1 -> stringResource(R.string.shell_fab_launch_hmmsim1)
        DetectedGame.NONE -> stringResource(R.string.shell_fab_launch_generic)
    }

    val currentDetectedGame by rememberUpdatedState(detectedGame)
    val currentPreferEnglish by rememberUpdatedState(preferEnglish)

    val launchGame: () -> Unit = remember(context, launchGameUseCase, scope, noGameMsg) {
        {
            if (currentDetectedGame == DetectedGame.NONE) {
                Toast.makeText(context, noGameMsg, Toast.LENGTH_SHORT).show()
            } else {
                scope.launch {
                    val activity = context as? Activity ?: return@launch
                    when (val result = launchGameUseCase.launch(activity)) {
                        is LaunchGameUseCase.Result.Launched -> Unit
                        is LaunchGameUseCase.Result.NoGameInstalled ->
                            Toast.makeText(context, noGameMsg, Toast.LENGTH_SHORT).show()
                        is LaunchGameUseCase.Result.LaunchFailed ->
                            Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    val onDestinationChange: (TopDestination) -> Unit = remember(exploreSearch, librarySearch) {
        { dest ->
            if (!onBlockIfTrainSwitchBusy()) {
                exploreSearch.clear()
                librarySearch.clear()
                selectedDestination = dest
            }
        }
    }
    val onToggleEnglish: () -> Unit = remember(scope, prefs) {
        {
            scope.launch { prefs.setPreferEnglish(!currentPreferEnglish) }
        }
    }
    val onTrainSwitchBusyChanged: (Boolean) -> Unit = remember { { isTrainSwitchBusy.value = it } }
    val onImportZip: (Uri) -> Unit = remember(importZipViewModel) {
        { uri -> importZipViewModel.submit(uri) }
    }

    val shellState = ShellState(
        selectedDestination = selectedDestination,
        onDestinationChange = onDestinationChange,
        adaptiveInfo = adaptiveInfo,
        exploreSearch = exploreSearch,
        librarySearch = librarySearch,
        preferEnglish = preferEnglish,
        onToggleEnglish = onToggleEnglish,
        bulletinLocaleState = bulletinLocaleState,
        fabContentDesc = fabContentDesc,
        launchGame = launchGame,
        catalogRepository = catalogRepository,
        configurator = configurator,
        totalUpdatable = totalUpdatable,
        onRequestFullReload = guardedRequestFullReload,
        onTrainSwitchBusyChanged = onTrainSwitchBusyChanged,
        onBlockIfTrainSwitchBusy = onBlockIfTrainSwitchBusy,
        onForceCancelTrainSwitch = onForceCancelTrainSwitch,
        onRegisterTrainSwitchCancel = onRegisterTrainSwitchCancel,
        onImportZip = onImportZip,
        mainViewModel = mainViewModel,
    )

    if (!isLandscape) {
        CompactShell(shellState)
    } else {
        WideShell(shellState)
    }

    if (importZipState.uri != null) {
        ImportZipDialog(viewModel = importZipViewModel)
    }
}

// ── Compact: NavHost outermost, NavigationSuiteScaffold in "home" ─

@Composable
private fun CompactShell(state: ShellState) {
    val context = LocalContext.current
    val navController = rememberNavController()
    // The NavHost builder is remembered by its captured inputs. Capture this stable State
    // holder instead of the frequently-changing ShellState value, and read .value only
    // inside destination content so count/language/navigation updates do not replace the graph.
    val latestState = rememberUpdatedState(state)

    ConsumePendingAction(
        state.mainViewModel,
        navController,
        state.onImportZip,
        state.onForceCancelTrainSwitch,
    )

    // NavHost is the outermost layer so that detail routes replace
    // the entire screen, covering the bottom NavigationBar.
    SlideNavHost(
        navController = navController,
        startDestination = Routes.HOME,
    ) {
        composable(Routes.HOME) {
            val currentState = latestState.value
            TscsNavigationSuite(currentState) {
                HomeScaffold(
                    state = currentState,
                    onPackClick = { id -> navController.navigate(Routes.packDetail(id)) },
                    onNavigateToTrainSwitch = { packId -> navController.navigate(Routes.trainSwitch(packId)) },
                    onNavigateToCacheManagement = { navController.navigate(Routes.CACHE_MANAGEMENT) },
                    onNavigateToOssLicenses = { navController.navigate(Routes.OSS_LICENSES) },
                )
            }
        }

        commonRoutes(
            navController = navController,
            stateProvider = { latestState.value },
            onExternalUrl = { url -> openExternalUrl(context, url) },
            onNavigateToTrainSwitch = { packId -> navController.navigate(Routes.trainSwitch(packId)) },
        )
    }
}

// ── Wide: Rail outside Row, content areas equal-width ─────────────

@Composable
private fun WideShell(state: ShellState) {
    val context = LocalContext.current
    val detailNavController = rememberNavController()
    val latestState = rememberUpdatedState(state)

    ConsumePendingAction(
        state.mainViewModel,
        detailNavController,
        state.onImportZip,
        state.onForceCancelTrainSwitch,
    )

    val currentBackStackEntry by detailNavController.currentBackStackEntryAsState()
    val canPopDetail = currentBackStackEntry != null &&
            currentBackStackEntry?.destination?.route != Routes.EMPTY
    BackHandler(canPopDetail) { detailNavController.popBackStack() }

    val navigateReplacingDetail: (String) -> Unit = remember(detailNavController, latestState) {
        { route ->
            if (!latestState.value.onBlockIfTrainSwitchBusy()) {
                detailNavController.navigate(route) {
                    popUpTo(Routes.EMPTY) { inclusive = false }
                }
            }
        }
    }

    // NavigationRail lives outside the Row so both content areas get 50% width.
    TscsNavigationSuite(state) {
        Row(Modifier.fillMaxSize()) {
            HomeScaffold(
                state = state,
                onPackClick = { id -> navigateReplacingDetail(Routes.packDetail(id)) },
                onNavigateToTrainSwitch = { packId -> navigateReplacingDetail(Routes.trainSwitch(packId)) },
                onNavigateToCacheManagement = { navigateReplacingDetail(Routes.CACHE_MANAGEMENT) },
                onNavigateToOssLicenses = { navigateReplacingDetail(Routes.OSS_LICENSES) },
                modifier = Modifier.weight(1f),
            )

            VerticalDivider(Modifier.fillMaxHeight())

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clipToBounds(),
            ) {
                SlideNavHost(
                    navController = detailNavController,
                    startDestination = Routes.EMPTY,
                ) {
                    composable(Routes.EMPTY) { EmptyDetailPlaceholder() }

                    commonRoutes(
                        navController = detailNavController,
                        stateProvider = { latestState.value },
                        onExternalUrl = { url -> openExternalUrl(context, url) },
                        onNavigateToTrainSwitch = { packId -> navigateReplacingDetail(Routes.trainSwitch(packId)) },
                    )
                }
            }
        }
    }
}

// ── Shared Shell Components ───────────────────────────────────────

@Composable
private fun TscsNavigationSuite(
    state: ShellState,
    content: @Composable () -> Unit,
) {
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            TopDestination.entries.forEach { dest ->
                item(
                    selected = state.selectedDestination == dest,
                    onClick = { state.onDestinationChange(dest) },
                    icon = { Icon(dest.icon, contentDescription = null) },
                    label = { Text(stringResource(dest.labelRes)) },
                )
            }
        },
        layoutType = NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(state.adaptiveInfo),
        content = content,
    )
}

@Composable
private fun HomeScaffold(
    state: ShellState,
    onPackClick: (String) -> Unit,
    onNavigateToTrainSwitch: (String?) -> Unit,
    onNavigateToCacheManagement: () -> Unit,
    onNavigateToOssLicenses: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { HomeTopBar(state) },
        floatingActionButton = {
            if (state.selectedDestination == TopDestination.EXPLORE) {
                FloatingActionButton(
                    onClick = state.launchGame,
                    shape = CircleShape
                ) {
                    Icon(Icons.Default.Train, contentDescription = state.fabContentDesc)
                }
            }
        },
    ) { innerPadding ->
        HomeContent(
            state = state,
            onPackClick = onPackClick,
            onNavigateToTrainSwitch = onNavigateToTrainSwitch,
            onNavigateToCacheManagement = onNavigateToCacheManagement,
            onNavigateToOssLicenses = onNavigateToOssLicenses,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
private fun SlideNavHost(
    navController: NavHostController,
    startDestination: String,
    modifier: Modifier = Modifier,
    builder: NavGraphBuilder.() -> Unit,
) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
        enterTransition = { slideInHorizontally(tween(300)) { it } },
        exitTransition = { slideOutHorizontally(tween(300)) { -it / 4 } },
        popEnterTransition = { slideInHorizontally(tween(300)) { -it / 4 } },
        popExitTransition = { slideOutHorizontally(tween(300)) { it } },
        builder = builder,
    )
}

private fun NavGraphBuilder.commonRoutes(
    navController: NavHostController,
    stateProvider: () -> ShellState,
    onExternalUrl: (String) -> Unit,
    onNavigateToTrainSwitch: (String?) -> Unit,
) {
    composable(
        route = Routes.PACK_DETAIL,
        arguments = listOf(navArgument("packId") { type = NavType.StringType }),
    ) { entry ->
        val packId = entry.arguments?.getString("packId") ?: return@composable
        val shellState = stateProvider()
        PackDetailScreen(
            identifier = packId,
            configurator = shellState.configurator,
            onExternalUrl = onExternalUrl,
            onNavigateBack = { navController.popBackStack() },
            onUploaderClick = { email -> navController.navigate(Routes.uploader(email)) },
            onNavigateToTrainSwitch = { onNavigateToTrainSwitch(packId) },
            onRequestFullReload = shellState.onRequestFullReload,
        )
    }
    composable(
        route = Routes.UPLOADER,
        arguments = listOf(navArgument("email") { type = NavType.StringType }),
    ) { entry ->
        val email = entry.arguments?.getString("email") ?: return@composable
        UploaderProfileScreen(
            email = email,
            onExternalUrl = onExternalUrl,
            onNavigateBack = { navController.popBackStack() },
            onPackClick = { id -> navController.navigate(Routes.packDetail(id)) },
        )
    }
    composable(
        route = Routes.TRAIN_SWITCH,
        arguments = listOf(navArgument("packId") { type = NavType.StringType; defaultValue = "" }),
    ) { entry ->
        val packId = entry.arguments?.getString("packId")?.takeIf { it.isNotBlank() }
        val shellState = stateProvider()
        TrainSwitchScreen(
            preSelectedRoutePackId = packId,
            onNavigateBack = { navController.popBackStack() },
            onBusyChanged = shellState.onTrainSwitchBusyChanged,
            onRegisterCancel = shellState.onRegisterTrainSwitchCancel,
        )
    }
    composable(Routes.CACHE_MANAGEMENT) {
        CacheManagementScreen(
            onNavigateBack = { navController.popBackStack() },
        )
    }
    composable(Routes.OSS_LICENSES) {
        OpenSourceLicensesScreen(
            onNavigateBack = { navController.popBackStack() },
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
                stringResource(R.string.shell_empty_select_pack),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            )
        }
    }
}

// ── TopAppBar & HomeContent ───────────────────────────────────────

@Composable
private fun AppBarTitle() {
    val appName = stringResource(R.string.app_name)
    val appNameExtension = stringResource(R.string.app_name_subtitle)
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

@Composable
private fun HomeTopBar(state: ShellState) {
    val searchState = when (state.selectedDestination) {
        TopDestination.EXPLORE -> state.exploreSearch
        TopDestination.LIBRARY -> state.librarySearch
        TopDestination.BULLETIN, TopDestination.SETTINGS -> null
    }

    TscsTopAppBar(
        titleContent = { AppBarTitle() },
        searchable = searchState != null,
        isSearchActive = searchState?.active ?: false,
        onSearchActiveChange = { searchState?.active = it },
        searchQuery = searchState?.query.orEmpty(),
        onSearchQueryChange = { searchState?.query = it },
        searchPlaceholder = if (searchState != null) stringResource(R.string.shell_search_placeholder) else "",
        actions = {
            when (state.selectedDestination) {
                TopDestination.EXPLORE -> {
                    IconButton(onClick = state.onToggleEnglish) {
                        Icon(
                            Icons.Default.Translate,
                            contentDescription = stringResource(R.string.settings_prefer_english),
                            tint = OnAppBarTeal.copy(alpha = if (state.preferEnglish) 1f else 0.5f),
                        )
                    }
                }
                TopDestination.BULLETIN -> {
                    if (state.bulletinLocaleState.locales.isNotEmpty()) {
                        BulletinLocaleDropdown(
                            locales = state.bulletinLocaleState.locales,
                            currentLocale = state.bulletinLocaleState.currentLocale,
                            onLocaleChange = { state.bulletinLocaleState.pendingChange = it },
                        )
                    }
                    if (state.totalUpdatable > 0) {
                        IconButton(onClick = { state.onDestinationChange(TopDestination.LIBRARY) }) {
                            BadgedBox(badge = { Badge { Text("${state.totalUpdatable}") } }) {
                                Icon(
                                    Icons.Default.Inbox,
                                    contentDescription = stringResource(R.string.shell_nav_library),
                                )
                            }
                        }
                    }
                }
                TopDestination.LIBRARY, TopDestination.SETTINGS -> Unit
            }
        },
    )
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
    state: ShellState,
    onPackClick: (String) -> Unit,
    onNavigateToTrainSwitch: (String?) -> Unit,
    onNavigateToCacheManagement: () -> Unit,
    onNavigateToOssLicenses: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state.selectedDestination) {
        TopDestination.EXPLORE -> ExploreScreen(
            searchQuery = state.exploreSearch.query,
            onPackClick = onPackClick,
            onRequestFullReload = state.onRequestFullReload,
            modifier = modifier,
        )
        TopDestination.LIBRARY -> LibraryScreen(
            searchQuery = state.librarySearch.query,
            onPackClick = onPackClick,
            onNavigateToTrainSwitch = { onNavigateToTrainSwitch(null) },
            onImportZip = state.onImportZip,
            modifier = modifier,
        )
        TopDestination.BULLETIN -> BulletinScreen(
            catalogRepository = state.catalogRepository,
            bulletinHolder = state.mainViewModel.bulletinHolder,
            modifier = modifier,
            onLocalesReady = state.bulletinLocaleState::onLocalesReady,
            pendingLocaleChange = state.bulletinLocaleState.pendingChange,
            onPendingLocaleChangeConsumed = { state.bulletinLocaleState.pendingChange = null },
        )
        TopDestination.SETTINGS -> SettingsScreen(
            onRequestFullReload = state.onRequestFullReload,
            onNavigateToCacheManagement = onNavigateToCacheManagement,
            onNavigateToOssLicenses = onNavigateToOssLicenses,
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
    onForceCancelTrainSwitch: () -> Boolean,
) {
    val action by mainViewModel.pendingAction.collectAsState()
    LaunchedEffect(action) {
        when (val a = action) {
            is PendingAction.OpenPack -> {
                val canceledRunningSwitch = onForceCancelTrainSwitch()
                if (canceledRunningSwitch &&
                    navController.currentBackStackEntry?.destination?.route == Routes.TRAIN_SWITCH
                ) {
                    navController.popBackStack()
                }
                navController.navigate(Routes.packDetail(a.packId))
                mainViewModel.consumeAction()
            }
            is PendingAction.ImportZip -> {
                onImportZip(a.uri)
                mainViewModel.consumeAction()
            }
            null -> Unit
        }
    }
}

private val shellLog = AppLog.logger("TscsAppShell")

private fun openExternalUrl(context: Context, url: String) {
    val normalized = normalizeExternalUrl(url) ?: return
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, normalized.toUri()))
    } catch (e: Exception) {
        shellLog.warn("Failed to open external URL: {}", normalized, e)
    }
}
