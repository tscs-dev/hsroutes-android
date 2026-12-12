package me.zincbox.tscs

import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import me.zincbox.tscs.ui.MainViewModel
import me.zincbox.tscs.ui.PendingAction
import me.zincbox.tscs.ui.navigation.NavRoute
import me.zincbox.tscs.ui.navigation.TscsAppShell
import me.zincbox.tscs.ui.splash.SplashChecklistScreen
import me.zincbox.tscs.ui.theme.HSRoutesTheme
import me.zincbox.tscs.ui.theme.LocalHqImageLoader

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val mainVm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Lock phones (smallestScreenWidthDp < 600) to portrait; allow tablets to rotate.
        if (resources.configuration.smallestScreenWidthDp < 600) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        enableEdgeToEdge()

        resolveIntent(intent)?.let { mainVm.setPendingAction(it) }

        setContent {
            HSRoutesTheme {
                val navController = rememberNavController()

                NavHost(
                    navController = navController,
                    startDestination = NavRoute.SplashChecklist,
                ) {
                    composable<NavRoute.SplashChecklist> {
                        SplashChecklistScreen(
                            onNavigateToMain = {
                                navController.navigate(NavRoute.Main) {
                                    popUpTo<NavRoute.SplashChecklist> { inclusive = true }
                                }
                            },
                        )
                    }
                    composable<NavRoute.Main> {
                        val mainVm: MainViewModel = hiltViewModel()
                        val totalUpdatable by mainVm.totalUpdatable.collectAsState()
                        CompositionLocalProvider(
                            LocalHqImageLoader provides mainVm.hqImageLoader,
                        ) {
                            TscsAppShell(
                                gameDetector = mainVm.gameDetector,
                                launchGameUseCase = mainVm.launchGameUseCase,
                                catalogRepository = mainVm.catalogRepository,
                                configurator = mainVm.configurator,
                                logger = mainVm.logger,
                                prefs = mainVm.prefs,
                                totalUpdatable = totalUpdatable,
                                mainViewModel = mainVm,
                                onRequestFullReload = {
                                    navController.navigate(NavRoute.SplashChecklist) {
                                        popUpTo<NavRoute.Main> { inclusive = true }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        resolveIntent(intent)?.let { mainVm.setPendingAction(it) }
    }

    /**
     * Resolve an [Intent] into a [PendingAction] if it matches supported patterns.
     *
     * Supported patterns:
     * - `bvecontentservice://androidcall/install.html?id={packId}` → [PendingAction.OpenPack]
     * - `bvecontentservice://pack/{packId}` → [PendingAction.OpenPack]
     * - `ACTION_VIEW` with `content://` or `file://` URI → [PendingAction.ImportZip]
     * - `ACTION_SEND` with `EXTRA_STREAM` URI → [PendingAction.ImportZip]
     */
    private fun resolveIntent(intent: Intent?): PendingAction? {
        if (intent == null) return null
        val action = intent.action
        val data = intent.data

        // Deep link: bvecontentservice:// scheme
        if (action == Intent.ACTION_VIEW && data != null && data.scheme == "bvecontentservice") {
            return resolveDeepLink(data)
        }

        // ACTION_VIEW with content:// or file:// URI → ZIP import
        if (action == Intent.ACTION_VIEW && data != null) {
            val scheme = data.scheme
            if (scheme == "content" || scheme == "file") {
                return PendingAction.ImportZip(data)
            }
        }

        // ACTION_SEND with EXTRA_STREAM → ZIP import
        if (action == Intent.ACTION_SEND) {
            val streamUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            if (streamUri != null) return PendingAction.ImportZip(streamUri)
        }

        return null
    }

    private fun resolveDeepLink(uri: Uri): PendingAction? {
        // Legacy format: bvecontentservice://androidcall/install.html?id={packId}
        val host = uri.host
        if (host == "androidcall") {
            val packId = uri.getQueryParameter("id")
            if (!packId.isNullOrBlank()) return PendingAction.OpenPack(packId)
        }

        // New format: bvecontentservice://pack/{packId}
        if (host == "pack") {
            val packId = uri.pathSegments?.firstOrNull()
            if (!packId.isNullOrBlank()) return PendingAction.OpenPack(packId)
        }

        return null
    }
}
