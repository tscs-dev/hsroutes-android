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
import androidx.compose.material3.rememberModalBottomSheetState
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
import me.zincbox.tscs.domain.model.EnqueueParams
import me.zincbox.tscs.domain.model.WebSheetMode

/**
 * Bottom-sheet that hosts a WebView for pre-download interactions:
 * source selection, guided download, autoOpen preview, or forceView.
 *
 * The sheet intercepts download triggers (DownloadListener, `bcs://startDownload`,
 * `bcs_hint_start_download`) and reports them via [onDownloadIntercepted].
 *
 * For [WebSheetMode.AUTO_OPEN], a "Continue Download" button is shown at the
 * bottom, which triggers [onContinueDownload] with the original `fileUrl`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreDownloadWebSheet(
    url: String,
    mode: WebSheetMode,
    params: EnqueueParams,
    showContinueButton: Boolean,
    configurator: WebViewConfigurator,
    onDownloadIntercepted: (url: String, cookie: String?, referer: String?, userAgent: String?) -> Unit,
    onContinueDownload: (EnqueueParams) -> Unit,
    onDismiss: () -> Unit,
    onExternalUrl: (String) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.PartiallyExpanded
    )
    var webView by remember { mutableStateOf<WebView?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    // Handle back press for WebView navigation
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
            // Loading indicator
            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // WebView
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
                                onDownloadIntercepted = { dlUrl, cookie, referer, userAgent ->
                                    // For bcs://startDownload with empty URL, use the original file URL
                                    val resolvedUrl = dlUrl.ifBlank { params.entryDownloadUrl }
                                    onDownloadIntercepted(resolvedUrl, cookie, referer, userAgent)
                                },
                                onExternalUrl = onExternalUrl,
                            )

                            // Wrap existing client to track loading state
                            val existingClient = webViewClient
                            webViewClient = object : android.webkit.WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView,
                                    request: android.webkit.WebResourceRequest,
                                ): Boolean = existingClient.shouldOverrideUrlLoading(view, request)

                                override fun onReceivedSslError(
                                    view: WebView,
                                    handler: android.webkit.SslErrorHandler,
                                    error: android.net.http.SslError,
                                ) = existingClient.onReceivedSslError(view, handler, error)

                                override fun onPageStarted(
                                    view: WebView,
                                    pageUrl: String?,
                                    favicon: android.graphics.Bitmap?,
                                ) {
                                    // A 302 hop replaces the document and Chromium
                                    // clears back to black while the next URL loads.
                                    view.enforceLightContent()
                                    isLoading = true
                                }

                                override fun onPageFinished(view: WebView, pageUrl: String?) {
                                    isLoading = false
                                }
                            }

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

            // "Continue Download" button — only for AUTO_OPEN mode
            if (showContinueButton) {
                Button(
                    onClick = { onContinueDownload(params) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(stringResource(R.string.btn_continue_download))
                }
            }
        }

        // Clean up WebView on dispose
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
