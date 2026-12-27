package me.zincbox.tscs.ui.detail

import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import me.zincbox.tscs.R
import me.zincbox.tscs.core.webview.OnDownloadIntercepted
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.core.webview.WebViewScenario
import me.zincbox.tscs.core.webview.enforceLightContent
import me.zincbox.tscs.domain.model.WebSheetPresentation

/**
 * Bottom sheet that hosts a WebView for one pre-download interaction:
 * an autoOpen notice, a guided download page, a source chooser, or browse-only content.
 *
 * Presentation is explicit: [WebSheetPresentation.FULL_SCREEN] opens at the fully-expanded
 * anchor; [WebSheetPresentation.HALF_SCREEN] opens at the partially-expanded anchor.
 *
 * The caller controls this stage's policy. Passing [onDownloadIntercepted] enables download
 * triggers and must only be done for the final guided/source-choice page. Passing
 * [onContinueRequested] enables the notice-confirmation link and is only used for an
 * autoOpen notice. With neither callback, triggers and links are safely consumed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreDownloadWebSheet(
    url: String,
    configurator: WebViewConfigurator,
    presentation: WebSheetPresentation = WebSheetPresentation.FULL_SCREEN,
    onDownloadIntercepted: ((url: String, cookie: String?, referer: String?, userAgent: String?) -> Unit)? = null,
    showContinueButton: Boolean = false,
    onContinueRequested: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onExternalUrl: (String) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = if (presentation == WebSheetPresentation.FULL_SCREEN) {
            setOf(SheetValue.Hidden, SheetValue.Expanded)
        } else {
            setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded)
        },
        confirmValueChange = { target ->
            // onDismissRequest only fires after the hide animation completes. Invalidate the
            // flow as soon as the sheet starts targeting Hidden so in-flight WebView callbacks
            // cannot enqueue after the user has started dismissing it.
            if (target == SheetValue.Hidden) onDismiss()
            true
        },
    )
    var webView by remember { mutableStateOf<WebView?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    // Let the page handle its own in-page history before the sheet handles back as dismiss.
    BackHandler(enabled = webView?.canGoBack() == true) {
        webView?.goBack()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                val extraHeaders = remember { configurator.buildExtraHeaders() }

                AndroidView(
                    factory = { context ->
                        WebView(context).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )

                            configurator.configure(
                                webView = this,
                                scenario = WebViewScenario.PRE_DOWNLOAD,
                                onDownloadIntercepted = onDownloadIntercepted?.let { callback ->
                                    OnDownloadIntercepted { dlUrl, cookie, referer, userAgent ->
                                        callback(dlUrl, cookie, referer, userAgent)
                                    }
                                },
                                onContinueRequested = onContinueRequested,
                                onExternalUrl = onExternalUrl,
                                onPageStarted = { isLoading = true },
                                onPageFinished = { isLoading = false },
                                onRenderProcessGone = { _ ->
                                    webView = null
                                    isLoading = false
                                },
                            )

                            loadUrl(url, extraHeaders)
                            // Factory runs before the view is attached. Chromium
                            // applies the night-mode clear color on attach, so
                            // set the light color again once it is on screen.
                            post { enforceLightContent() }
                            webView = this
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (showContinueButton) {
                Button(
                    onClick = { onContinueRequested?.invoke() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(stringResource(R.string.detail_btn_continue_download))
                }
            }
        }

        DisposableEffect(Unit) {
            onDispose {
                webView?.apply {
                    stopLoading()
                    destroy()
                }
            }
        }
    }
}
