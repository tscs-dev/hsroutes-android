package me.zincbox.tscs.ui.detail

import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import me.zincbox.tscs.R
import me.zincbox.tscs.core.webview.UgcChildWindowCallbacks
import me.zincbox.tscs.core.webview.UgcJsBridgeCallbacks
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.core.webview.WebViewScenario
import me.zincbox.tscs.ui.theme.AppBarTeal
import me.zincbox.tscs.ui.theme.OnAppBarTeal
import kotlin.time.Duration.Companion.milliseconds

/** Full-screen UGC comments page with two-line AppBar. */
@Composable
fun UgcCommentsScreen(
    packName: String,
    url: String,
    configurator: WebViewConfigurator,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var oauthChildWebView by remember { mutableStateOf<WebView?>(null) }
    var loadedUrl by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var reloadTrigger by remember { mutableIntStateOf(0) }
    var lastSettledUrl by remember { mutableStateOf<String?>(null) }

    val extraHeaders = remember(configurator) { configurator.buildExtraHeaders() }
    val childCallbacks = remember {
        object : UgcChildWindowCallbacks {
            override fun onChildWindowCreated(childWebView: WebView) {
                oauthChildWebView = childWebView
            }

            override fun onChildWindowClosed(childWebView: WebView) {
                oauthChildWebView = null
                (childWebView.parent as? ViewGroup)?.removeView(childWebView)
                childWebView.stopLoading()
                childWebView.destroy()
            }
        }
    }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var hasThirdPartyAds by remember { mutableStateOf(false) }
    var adBannerDismissed by remember { mutableStateOf(false) }

    val jsBridgeCallbacks = remember(mainHandler) {
        object : UgcJsBridgeCallbacks {
            override fun onThirdPartyAds(hasAds: Boolean) {
                if (hasAds) {
                    mainHandler.post { hasThirdPartyAds = true }
                }
            }
        }
    }

    LaunchedEffect(webViewRef, reloadTrigger) {
        val webView = webViewRef ?: return@LaunchedEffect
        if (reloadTrigger > 0) {
            isLoading = true
            progress = 0
            lastSettledUrl = null
            withTimeoutOrNull(500L.milliseconds) {
                while (webView.progress >= 100) {
                    delay(32L.milliseconds)
                }
            }
        }

        var maxProgress = 0
        var lastRawProgress = -1
        var stalledMs = 0L

        while (isActive) {
            val current = webView.progress
            val currentUrl = webView.url

            if (!isLoading) {
                // Only start a new progress cycle if main-frame URL actually changed
                if (current < 100 && currentUrl != null && currentUrl != lastSettledUrl) {
                    isLoading = true
                    maxProgress = current
                    progress = current
                    stalledMs = 0L
                }
            } else {
                // Monotonic clamp: never let the visible progress bar move backwards
                if (current > maxProgress) {
                    maxProgress = current
                    progress = maxProgress
                }

                if (current >= 100) {
                    progress = 100
                    isLoading = false
                    lastSettledUrl = currentUrl
                    stalledMs = 0L
                } else {
                    if (maxProgress >= 80 && current == lastRawProgress) {
                        stalledMs += 100L
                        if (stalledMs >= 5000L) {
                            isLoading = false
                            lastSettledUrl = currentUrl
                        }
                    } else if (current != lastRawProgress) {
                        stalledMs = 0L
                    }
                }
            }

            lastRawProgress = current
            delay(100L.milliseconds)
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            stringResource(R.string.comments_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            packName,
                            style = MaterialTheme.typography.bodySmall,
                            color = OnAppBarTeal.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_cd_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AppBarTeal,
                    titleContentColor = OnAppBarTeal,
                    navigationIconContentColor = OnAppBarTeal,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
        ) {
            AnimatedVisibility(
                visible = hasThirdPartyAds && !adBannerDismissed,
                enter = expandVertically() + fadeIn(tween(200)),
                exit = shrinkVertically() + fadeOut(tween(200)),
            ) {
                ThirdPartyAdBanner(
                    onDismiss = { adBannerDismissed = true },
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                AndroidView(
                    factory = { context ->
                        val webView = WebView(context).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            configurator.configure(
                                webView = this,
                                scenario = WebViewScenario.UGC_COMMENT,
                                ugcChildWindowCallbacks = childCallbacks,
                                ugcJsBridgeCallbacks = jsBridgeCallbacks,
                                onRenderProcessGone = { _ ->
                                    oauthChildWebView?.let { childCallbacks.onChildWindowClosed(it) }
                                    oauthChildWebView = null
                                    webViewRef = null
                                },
                            )
                            webViewRef = this
                        }
                        SwipeRefreshLayout(context).apply {
                            isEnabled = webView.scrollY == 0
                            webView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
                                isEnabled = scrollY == 0
                            }
                            setOnRefreshListener {
                                isRefreshing = false
                                isLoading = true
                                progress = 0
                                hasThirdPartyAds = false
                                reloadTrigger++
                                webView.reload()
                            }
                            addView(webView)
                        }.also {
                            loadedUrl = url
                            webView.loadUrl(url, extraHeaders)
                        }
                    },
                    update = {
                        val webView = webViewRef
                        if (webView != null && loadedUrl != url) {
                            loadedUrl = url
                            isLoading = true
                            progress = 0
                            hasThirdPartyAds = false
                            adBannerDismissed = false
                            reloadTrigger++
                            webView.loadUrl(url, extraHeaders)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                UgcLoadProgressBar(
                    visible = isLoading,
                    progress = progress,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }
    }

    // OAuth child window dialog
    val child = oauthChildWebView
    if (child != null) {
        OAuthChildDialog(
            childWebView = child,
            onDismiss = {
                oauthChildWebView = null
                (child.parent as? ViewGroup)?.removeView(child)
                child.stopLoading()
                child.destroy()
                isLoading = true
                progress = 0
                reloadTrigger++
                webViewRef?.reload()
            },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            oauthChildWebView?.apply {
                (parent as? ViewGroup)?.removeView(this)
                stopLoading()
                destroy()
            }
            oauthChildWebView = null
            webViewRef?.apply {
                (parent as? ViewGroup)?.removeView(this)
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }
}

/** Full-screen dialog hosting the OAuth child WebView (e.g. GitHub login via Utterances). */
@Composable
private fun OAuthChildDialog(
    childWebView: WebView,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.comments_dialog_oauth_title)) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = stringResource(R.string.common_cd_close),
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            AndroidView(
                factory = { childWebView },
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize(),
            )
        }
    }
}

@Composable
private fun UgcLoadProgressBar(
    visible: Boolean,
    progress: Int,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(300)),
        modifier = modifier,
    ) {
        val animatedProgress by animateFloatAsState(
            targetValue = (progress / 100f).coerceIn(0.05f, 1f),
            animationSpec = tween(durationMillis = 200),
            label = "comment_load_progress",
        )
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp),
            trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        )
    }
}

const val ALLOW_DISMISS_DISCLAIMER_BANNER = false

@Composable
private fun ThirdPartyAdBanner(
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(
                start = 12.dp,
                end = if (onDismiss != null) 4.dp else 12.dp,
                top = 8.dp,
                bottom = 8.dp,
            ),
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.comments_banner_ad_warning),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            @Suppress("SimplifyBooleanWithConstants")
            if (onDismiss != null && ALLOW_DISMISS_DISCLAIMER_BANNER) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.common_cd_close),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}
