package me.zincbox.tscs.ui.component

import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import me.zincbox.tscs.core.webview.BcsJsBridgeCallbacks
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.core.webview.WebViewScenario
import me.zincbox.tscs.data.repository.ContentRepository

/**
 * Renders server-provided HTML description in a Scenario 1 WebView
 * with Material 3 theme CSS injection and `window.bcs` JS Bridge.
 */
@Composable
fun RichContentRenderer(
    html: String?,
    configurator: WebViewConfigurator,
    onExternalUrl: (String) -> Unit,
    onZoomMedia: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (html.isNullOrBlank()) return

    val bgColor = MaterialTheme.colorScheme.surface
    val textColor = MaterialTheme.colorScheme.onSurface
    val linkColor = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current

    val cssBlock = remember(bgColor, textColor, linkColor) {
        val bg = colorToHex(bgColor.toArgb())
        val fg = colorToHex(textColor.toArgb())
        val lk = colorToHex(linkColor.toArgb())
        """
        body { background-color: $bg; color: $fg; font-family: sans-serif;
               font-size: 14px; line-height: 1.6; margin: 0; padding: 8px; word-wrap: break-word; }
        a { color: $lk; }
        img { max-width: 100%; height: auto; cursor: pointer; }
        """.trimIndent()
    }

    val wrappedHtml = remember(html, cssBlock) {
        ContentRepository.wrapWithThemeCss(html, cssBlock)
    }

    var webViewHeight by rememberSaveable { mutableIntStateOf(400) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    AndroidView(
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                setBackgroundColor(bgColor.toArgb())

                configurator.configure(
                    webView = this,
                    scenario = WebViewScenario.RICH_DESCRIPTION,
                    onExternalUrl = onExternalUrl,
                    jsBridgeCallbacks = object : BcsJsBridgeCallbacks {
                        override fun onResizeView(heightPx: Int) {
                            webViewHeight = heightPx
                        }
                        override fun onPopupZoomWeb(url: String) {
                            onZoomMedia(url)
                        }
                    },
                )
                loadDataWithBaseURL(null, wrappedHtml, "text/html", "utf-8", null)
                webViewRef = this
            }
        },
        update = { webView ->
            webView.setBackgroundColor(bgColor.toArgb())
            webView.loadDataWithBaseURL(null, wrappedHtml, "text/html", "utf-8", null)
        },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = with(density) { webViewHeight.toDp() }.coerceAtLeast(100.dp)),
    )

    DisposableEffect(Unit) {
        onDispose { webViewRef?.destroy() }
    }
}

private fun colorToHex(argb: Int): String {
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    return "#%02x%02x%02x".format(r, g, b)
}
