package me.zincbox.tscs

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import me.zincbox.tscs.ui.MainViewModel
import me.zincbox.tscs.ui.navigation.NavRoute
import me.zincbox.tscs.ui.navigation.TscsAppShell
import me.zincbox.tscs.ui.splash.SplashChecklistScreen
import me.zincbox.tscs.ui.theme.HSRoutesTheme
import me.zincbox.tscs.ui.theme.LocalHqImageLoader

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Lock phones (smallestScreenWidthDp < 600) to portrait; allow tablets to rotate.
        if (resources.configuration.smallestScreenWidthDp < 600) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        enableEdgeToEdge()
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
}
