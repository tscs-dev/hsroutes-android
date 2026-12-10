package me.zincbox.tscs

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import me.zincbox.tscs.ui.navigation.NavRoute
import me.zincbox.tscs.ui.splash.SplashChecklistScreen
import me.zincbox.tscs.ui.theme.HSRoutesTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                        // Placeholder — full TscsAppShell comes in Milestone 5
                        Scaffold { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Hmmsim Routes\n主界面将在 Milestone 5 实现",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
