package me.zincbox.tscs.core.webview

import android.graphics.Color
import android.net.http.SslError
import android.os.Build
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.DownloadListener
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import me.zincbox.tscs.BuildConfig
import me.zincbox.tscs.core.crypto.ChecksumSigner
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.core.network.ClientMetadataInterceptor
import me.zincbox.tscs.core.network.IpLiteralUtils
import me.zincbox.tscs.core.network.UserAgentProvider
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * WebView display scenarios per general-plan §5.3 security matrix.
 */
enum class WebViewScenario {
    /** Rich-text description / source announcement via `loadDataWithBaseURL`. */
    RICH_DESCRIPTION,
    /** Bulletin homepage loaded via `loadUrl`. */
    BULLETIN,
    /** Pre-download source selection / guided download / autoOpen page. */
    PRE_DOWNLOAD,
    /** UGC comment section (Utterances); needs 3rd-party cookies + multi-window. */
    UGC_COMMENT,
}

/**
 * Callback interface for download interception events within a [PRE_DOWNLOAD] WebView.
 */
fun interface OnDownloadIntercepted {
    fun onIntercepted(url: String, cookie: String?, referer: String?, userAgent: String?)
}

/**
 * Callback interface for `window.bcs` JS Bridge in [RICH_DESCRIPTION] scenarios.
 */
interface BcsJsBridgeCallbacks {
    fun onResizeView(heightPx: Int)
    fun onPopupZoomWeb(url: String)
}

/**
 * Unified WebView initialiser that enforces the §5.3 minimum-privilege security
 * baseline and applies per-scenario configuration (JS, DOM storage, cookies,
 * multi-window, JS bridge).
 *
 * All WebViews in the application **must** be initialised through this class.
 */
@Singleton
class WebViewConfigurator @Inject constructor(
    private val uaProvider: UserAgentProvider,
    private val identityManager: DeviceIdentityManager,
    private val interceptor: ClientMetadataInterceptor,
) {

    // ── Public API ─────────────────────────────────────────────────

    /**
     * Applies the security baseline and scenario-specific settings to [webView].
     *
     * For [WebViewScenario.PRE_DOWNLOAD], an [OnDownloadIntercepted] callback
     * must be provided; it will be invoked when the page triggers a download
     * (via `DownloadListener`, `bcs://startDownload`, or `bcs_hint_start_download`).
     */
    fun configure(
        webView: WebView,
        scenario: WebViewScenario,
        onDownloadIntercepted: OnDownloadIntercepted? = null,
        onExternalUrl: ((String) -> Unit)? = null,
        jsBridgeCallbacks: BcsJsBridgeCallbacks? = null,
    ) {
        applySecurityBaseline(webView)
        applyScenarioSettings(webView, scenario, onDownloadIntercepted, onExternalUrl, jsBridgeCallbacks)
    }

    /**
     * Builds the full `X-BCS-*` header map for `webView.loadUrl(url, headers)`.
     */
    fun buildExtraHeaders(): Map<String, String> {
        val uuid = identityManager.currentUuid.value
        val lang = if (interceptor.cachedPreferEnglish) "en" else Locale.getDefault().toLanguageTag()

        return mapOf(
            "User-Agent" to uaProvider.getFullUserAgent(),
            "X-Requested-With" to "me.zincbox.tscs",
            "Referer" to ClientMetadataInterceptor.DEFAULT_REFERER,
            "X-BCS-UUID" to uuid,
            "X-BCS-VERSION" to BuildConfig.VERSION_NAME,
            "X-BCS-VERSION-CODE" to BuildConfig.VERSION_CODE.toString(),
            "X-BCS-CLIENT" to "me.zincbox.tscs",
            "X-BCS-SDK" to Build.VERSION.SDK_INT.toString(),
            "X-BCS-LANG" to lang,
            "X-BCS-CHECKSUM" to ChecksumSigner.signApi(uuid),
        )
    }

    // ── Baseline (all scenarios) ───────────────────────────────────

    private fun applySecurityBaseline(webView: WebView) {
        webView.enforceLightContent()
        webView.settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            saveFormData = false
            userAgentString = uaProvider.getFullUserAgent()
        }
    }

    // ── Per-scenario ───────────────────────────────────────────────

    private fun applyScenarioSettings(
        webView: WebView,
        scenario: WebViewScenario,
        onDownloadIntercepted: OnDownloadIntercepted?,
        onExternalUrl: ((String) -> Unit)?,
        jsBridgeCallbacks: BcsJsBridgeCallbacks?,
    ) {
        when (scenario) {
            WebViewScenario.RICH_DESCRIPTION -> configureRichDescription(webView, onExternalUrl, jsBridgeCallbacks)
            WebViewScenario.BULLETIN -> configureBulletin(webView, onExternalUrl)
            WebViewScenario.PRE_DOWNLOAD -> configurePreDownload(webView, onDownloadIntercepted, onExternalUrl)
            WebViewScenario.UGC_COMMENT -> configureUgcComment(webView)
        }
    }

    // ── Scenario 1: Rich-text description / source announcement ───

    private fun configureRichDescription(
        webView: WebView,
        onExternalUrl: ((String) -> Unit)?,
        jsBridgeCallbacks: BcsJsBridgeCallbacks?,
    ) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            setSupportMultipleWindows(false)
        }

        CookieManager.getInstance().setAcceptCookie(false)

        if (jsBridgeCallbacks != null) {
            webView.addJavascriptInterface(object {
                @JavascriptInterface
                fun resizeView(heightPx: Int) {
                    jsBridgeCallbacks.onResizeView(heightPx)
                }

                @JavascriptInterface
                fun popupZoomWeb(url: String) {
                    jsBridgeCallbacks.onPopupZoomWeb(url)
                }
            }, "bcs")
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                onExternalUrl?.invoke(request.url.toString())
                return true
            }
        }
    }

    // ── Scenario 2: Bulletin homepage ──────────────────────────────

    private fun configureBulletin(webView: WebView, onExternalUrl: ((String) -> Unit)?) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportMultipleWindows(false)
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, false)
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (!isBcsHost(url)) {
                    onExternalUrl?.invoke(url)
                    return true
                }
                return false
            }
        }
    }

    // ── Scenario 3: Pre-download (source choose / guided / autoOpen) ──

    private fun configurePreDownload(
        webView: WebView,
        onDownloadIntercepted: OnDownloadIntercepted?,
        onExternalUrl: ((String) -> Unit)?,
    ) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportMultipleWindows(false)
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, false)
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()

                // bcs://startDownload protocol
                if (url.equals("bcs://startDownload", ignoreCase = true) ||
                    url.equals("bcs://startdownload", ignoreCase = true)
                ) {
                    onDownloadIntercepted?.onIntercepted(
                        url = "", cookie = null,
                        referer = view.url, userAgent = null,
                    )
                    return true
                }

                // bcs_hint_start_download URL suffix
                if (url.contains("bcs_hint_start_download")) {
                    val cookie = CookieManager.getInstance().getCookie(url)
                    onDownloadIntercepted?.onIntercepted(
                        url = url, cookie = cookie,
                        referer = view.url, userAgent = null,
                    )
                    return true
                }

                return false
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                val host = error.url?.let { android.net.Uri.parse(it).host } ?: ""
                if (IpLiteralUtils.isIpLiteral(host)) {
                    handler.proceed()
                } else {
                    handler.cancel()
                }
            }
        }

        // DownloadListener for file downloads triggered by the page
        webView.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimetype, contentLength ->
            val cookie = CookieManager.getInstance().getCookie(url)
            onDownloadIntercepted?.onIntercepted(
                url = url, cookie = cookie,
                referer = webView.url, userAgent = userAgent,
            )
        })
    }

    // ── Scenario 4: UGC comment section ───────────────────────────

    private fun configureUgcComment(webView: WebView) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            // Utterances needs third-party cookies for cross-origin iframe
            setAcceptThirdPartyCookies(webView, true)
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView, isDialog: Boolean,
                isUserGesture: Boolean, resultMsg: android.os.Message,
            ): Boolean {
                // The child WebView for GitHub OAuth is handled by the
                // calling Compose UI (creates a full-screen dialog).
                // Return false here — the actual onCreateWindow logic is
                // wired up by the UGC Compose integration in Milestone 5.
                return false
            }
        }
    }

    // ── Helpers ────────────────────────────────────────────────────

    private fun isBcsHost(url: String): Boolean {
        val host = android.net.Uri.parse(url).host ?: return false
        return host.endsWith("zbx1425.cn") || host.endsWith("bvecs.zbx1425.cn")
    }
}

/**
 * Keeps a WebView on the light scheme. The app theme disables Force Dark, and
 * this repeats that on the view: a parent that still allows Force Dark would
 * otherwise darken the page, and [WebSettingsCompat.setAlgorithmicDarkeningAllowed]
 * is ignored while Force Dark is active.
 *
 * An empty document — the gap before the first byte, and every hop of a 302 —
 * otherwise clears to black when the device night mode is on. [setBackgroundColor]
 * is the color Chromium uses until the page paints its own background.
 *
 * Safe to call before [WebSettings] are customised, and again from
 * `onPageStarted`. Pages that do not go through [WebViewConfigurator] must
 * call this themselves.
 */
fun WebView.enforceLightContent() {
    setBackgroundColor(Color.WHITE)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        isForceDarkAllowed = false
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
        WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false)
    }
}
