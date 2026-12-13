package me.zincbox.tscs.ui.bulletin

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import me.zincbox.tscs.R
import me.zincbox.tscs.core.webview.BulletinJsBridgeCallbacks
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.core.webview.WebViewScenario
import me.zincbox.tscs.data.repository.CatalogRepository
import androidx.core.net.toUri

/**
 * Bulletin / homepage screen. Loads the source's homepage URL in a Scenario 2
 * WebView (JS + DOM Storage + first-party cookies + locale JS Bridge).
 * Supports BackHandler for in-page navigation history and pull-to-refresh.
 */
@Composable
fun BulletinScreen(
    catalogRepository: CatalogRepository,
    configurator: WebViewConfigurator,
    modifier: Modifier = Modifier,
    onLocalesReady: (localesJson: String, currentLocale: String) -> Unit = { _, _ -> },
    pendingLocaleChange: String? = null,
    onPendingLocaleChangeConsumed: () -> Unit = {},
) {
    val catalogState by catalogRepository.state.collectAsState()
    val homepageUrl = catalogState.endpoints.homepage

    if (homepageUrl.isNullOrBlank()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.bulletin_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    val extraHeaders = remember { configurator.buildExtraHeaders() }

    // Consume pending locale change from AppBar dropdown
    LaunchedEffect(pendingLocaleChange) {
        val code = pendingLocaleChange ?: return@LaunchedEffect
        webViewRef?.evaluateJavascript(
            "window.bcsBulletin&&window.bcsBulletin.onLocaleChanged('${code.replace("'", "\\'")}')",
            null,
        )
        onPendingLocaleChangeConsumed()
    }

    BackHandler(enabled = canGoBack) {
        webViewRef?.goBack()
    }

    Box(modifier = modifier.fillMaxSize()) {
        var isLoading by remember { mutableStateOf(true) }

        AndroidView(
            factory = { ctx ->
                val webView = WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    configurator.configure(
                        webView = this,
                        scenario = WebViewScenario.BULLETIN,
                        onExternalUrl = { url ->
                            try {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                            } catch (_: Exception) { }
                        },
                        bulletinJsBridgeCallbacks = object : BulletinJsBridgeCallbacks {
                            override fun onBulletinReady(localesJson: String, currentLocale: String) {
                                onLocalesReady(localesJson, currentLocale)
                            }
                        },
                    )
                    val configuredClient = webViewClient
                    webViewClient = object : android.webkit.WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: android.webkit.WebResourceRequest,
                        ): Boolean = configuredClient.shouldOverrideUrlLoading(view, request)

                        override fun onPageFinished(view: WebView, url: String?) {
                            configuredClient.onPageFinished(view, url)
                            canGoBack = view.canGoBack()
                            isLoading = false
                        }

                        override fun doUpdateVisitedHistory(
                            view: WebView,
                            url: String?,
                            isReload: Boolean,
                        ) {
                            configuredClient.doUpdateVisitedHistory(view, url, isReload)
                            canGoBack = view.canGoBack()
                        }
                    }
                    webViewRef = this
                }

                SwipeRefreshLayout(ctx).apply {
                    webView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
                        isEnabled = scrollY == 0
                    }
                    setOnRefreshListener {
                        webView.reload()
                        isRefreshing = false
                    }
                    addView(webView)
                }.also {
                    webView.loadUrl(homepageUrl, extraHeaders)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
        }
    }
}
