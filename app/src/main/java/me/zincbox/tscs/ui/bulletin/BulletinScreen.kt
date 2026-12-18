package me.zincbox.tscs.ui.bulletin

import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import me.zincbox.tscs.data.repository.CatalogRepository

/**
 * Bulletin / homepage screen. Reuses the preloaded Scenario 2 WebView
 * managed by [BulletinWebViewHolder].
 */
@Composable
fun BulletinScreen(
    catalogRepository: CatalogRepository,
    bulletinHolder: BulletinWebViewHolder,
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

    val isLoading by bulletinHolder.isLoading.collectAsState()
    val canGoBack by bulletinHolder.canGoBack.collectAsState()
    val localesPayload by bulletinHolder.locales.collectAsState()
    var attachedWebView by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(localesPayload) {
        localesPayload?.let { onLocalesReady(it.localesJson, it.currentLocale) }
    }

    LaunchedEffect(homepageUrl) {
        bulletinHolder.preload(homepageUrl)
    }

    LaunchedEffect(pendingLocaleChange, attachedWebView) {
        val code = pendingLocaleChange ?: return@LaunchedEffect
        val webView = attachedWebView ?: return@LaunchedEffect
        webView.evaluateJavascript(
            "window.bcsBulletin&&window.bcsBulletin.onLocaleChanged('${code.replace("'", "\\'")}')",
            null,
        )
        onPendingLocaleChangeConsumed()
    }

    BackHandler(enabled = canGoBack) {
        attachedWebView?.goBack()
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                val webView = bulletinHolder.acquire(ctx, homepageUrl).also {
                    attachedWebView = it
                }
                SwipeRefreshLayout(ctx).apply {
                    isEnabled = webView.scrollY == 0
                    webView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
                        isEnabled = scrollY == 0
                    }
                    setOnRefreshListener {
                        webView.reload()
                        isRefreshing = false
                    }
                    addView(webView)
                }
            },
            onRelease = { swipeRefresh ->
                attachedWebView?.let { webView ->
                    bulletinHolder.release(webView, swipeRefresh)
                }
                attachedWebView = null
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }
    }
}
