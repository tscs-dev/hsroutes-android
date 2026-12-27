package me.zincbox.tscs

import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dagger.hilt.android.AndroidEntryPoint
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.data.telemetry.Telemetry
import me.zincbox.tscs.ui.MainViewModel
import me.zincbox.tscs.ui.PendingAction
import me.zincbox.tscs.ui.navigation.TscsAppShell
import me.zincbox.tscs.ui.splash.SplashChecklistScreen
import me.zincbox.tscs.ui.theme.HSRoutesTheme
import me.zincbox.tscs.ui.theme.LocalLqImageLoader
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var telemetry: Telemetry

    @Inject
    lateinit var inventoryManager: HmmsimInventoryManager

    private val mainVm: MainViewModel by viewModels()
    private val log = AppLog.logger<MainActivity>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (resources.configuration.smallestScreenWidthDp < 600) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            resolveIntent(intent)?.let { mainVm.setPendingAction(it) }
        }

        setContent {
            HSRoutesTheme {
                val isInitialized by mainVm.isInitialized.collectAsState()
                val reloadCount by mainVm.reloadCount.collectAsState()
                val catalogState by mainVm.catalogRepository.state.collectAsState()
                val homepageUrl = catalogState.endpoints.homepage

                // Splash 阶段空闲预热 WebView 内核
                LaunchedEffect(reloadCount) {
                    mainVm.bulletinHolder.warmUpOnIdle()
                }

                // 一旦拿到 homepageUrl（无论同步成功还是离线快照），立即开始后台加载
                LaunchedEffect(homepageUrl, reloadCount) {
                    if (!homepageUrl.isNullOrBlank()) {
                        mainVm.bulletinHolder.preload(homepageUrl)
                    }
                }

                LaunchedEffect(isInitialized) {
                    if (isInitialized) {
                        telemetry.onMainReady(
                            inventoryManager.inventory.value,
                            inventoryManager.lastScanSucceeded,
                        )
                    }
                }

                if (!isInitialized) {
                    SplashChecklistScreen(
                        onNavigateToMain = { mainVm.markInitialized() },
                        viewModel = hiltViewModel(key = "splash_$reloadCount"),
                    )
                } else {
                    val totalUpdatable by mainVm.totalUpdatable.collectAsState()
                    CompositionLocalProvider(
                        LocalLqImageLoader provides mainVm.lqImageLoader,
                    ) {
                        TscsAppShell(
                            gameDetector = mainVm.gameDetector,
                            launchGameUseCase = mainVm.launchGameUseCase,
                            catalogRepository = mainVm.catalogRepository,
                            configurator = mainVm.configurator,
                            prefs = mainVm.prefs,
                            totalUpdatable = totalUpdatable,
                            mainViewModel = mainVm,
                            onRequestFullReload = { mainVm.requestReload() },
                        )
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
     * - `hsroutes:///packages/{packId}` → [PendingAction.OpenPack]
     * - `ACTION_VIEW` with `content://` or `file://` URI → [PendingAction.ImportZip]
     * - `ACTION_SEND` with `EXTRA_STREAM` URI → [PendingAction.ImportZip]
     */
    private fun resolveIntent(intent: Intent?): PendingAction? {
        if (intent == null) return null
        val action = intent.action
        val data = intent.data
        if (action == Intent.ACTION_MAIN && data == null) return null
        log.info("Intent: action={} data={}", action, data)

        // Deep link: hsroutes:// scheme
        if (action == Intent.ACTION_VIEW && data != null && data.scheme == "hsroutes") {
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
            val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                // EXTRA_STREAM comes from an exported activity and is not type-guaranteed.
                // Read it as Any? and safely reject values that are not a Uri.
                intent.extras?.get(Intent.EXTRA_STREAM) as? Uri
            }
            if (streamUri != null) return PendingAction.ImportZip(streamUri)
        }

        log.debug("Unresolved intent: action={} data={}", action, data)
        return null
    }

    private fun resolveDeepLink(uri: Uri): PendingAction? {
        val segments = uri.pathSegments.orEmpty()
        if (segments.isEmpty()) return null

        val type = segments[0]
        val rest = segments.drop(1)
        return when (type) {
            "packages" -> {
                val packId = rest.joinToString("/").takeIf { it.isNotBlank() } ?: return null
                PendingAction.OpenPack(packId)
            }
            else -> null
        }
    }
}
