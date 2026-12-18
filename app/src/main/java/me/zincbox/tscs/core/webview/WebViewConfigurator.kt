package me.zincbox.tscs.core.webview

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.http.SslError
import android.os.Build
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.net.toUri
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
 * Callback interface for download interception events within a [WebViewScenario.PRE_DOWNLOAD] WebView.
 */
fun interface OnDownloadIntercepted {
    fun onIntercepted(url: String, cookie: String?, referer: String?, userAgent: String?)
}

/**
 * Callback interface for `window.bcs` JS Bridge in [WebViewScenario.RICH_DESCRIPTION] scenarios.
 */
interface BcsJsBridgeCallbacks {
    fun onResizeView(heightPx: Int)
    fun onPopupZoomWeb(url: String)
}

/**
 * Callback interface for `window.bcs` JS Bridge in [WebViewScenario.BULLETIN] scenarios.
 * Called from the JavaBridge thread — implementations must post to main thread if needed.
 */
interface BulletinJsBridgeCallbacks {
    /** Web page is ready; [localesJson] is a JSON array of `{code, label}` objects. */
    fun onBulletinReady(localesJson: String, currentLocale: String)
}

/**
 * Callback interface for `window.bcs` JS Bridge in [WebViewScenario.UGC_COMMENT] scenarios.
 * Called from the JavaBridge thread — implementations must post to main thread if needed.
 */
interface UgcJsBridgeCallbacks {
    /** Called when the UGC page reports that third-party ads may be present. */
    fun onThirdPartyAds(hasAds: Boolean)
}

/**
 * Callback interface for multi-window management in [WebViewScenario.UGC_COMMENT] scenarios.
 * Used for GitHub OAuth popup handling via Utterances.
 */
interface UgcChildWindowCallbacks {
    /** Called when `onCreateWindow` is triggered; [childWebView] is the pre-configured child. */
    fun onChildWindowCreated(childWebView: WebView)
    /** Called when `onCloseWindow` is triggered; the child should be removed and destroyed. */
    fun onChildWindowClosed(childWebView: WebView)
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
        bulletinJsBridgeCallbacks: BulletinJsBridgeCallbacks? = null,
        ugcChildWindowCallbacks: UgcChildWindowCallbacks? = null,
        ugcJsBridgeCallbacks: UgcJsBridgeCallbacks? = null,
    ) {
        applySecurityBaseline(webView)
        applyScenarioSettings(webView, scenario, onDownloadIntercepted, onExternalUrl,
            jsBridgeCallbacks, bulletinJsBridgeCallbacks, ugcChildWindowCallbacks, ugcJsBridgeCallbacks)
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

    // ── Shared helpers ───────────────────────────────────────────────

    /**
     * Returns `true` (and routes to [onExternalUrl]) when [url] has a non-web scheme
     * such as `mailto:`, `tel:`, `geo:`, `sms:`, etc.  Call this inside
     * `shouldOverrideUrlLoading` before any scenario-specific logic.
     */
    private fun handleExternalSchemeIfNeeded(
        url: String,
        onExternalUrl: ((String) -> Unit)?,
    ): Boolean {
        val scheme = url.toUri().scheme?.lowercase() ?: return false
        if (scheme in WEB_SCHEMES) return false
        onExternalUrl?.invoke(url)
        return true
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
        bulletinJsBridgeCallbacks: BulletinJsBridgeCallbacks?,
        ugcChildWindowCallbacks: UgcChildWindowCallbacks?,
        ugcJsBridgeCallbacks: UgcJsBridgeCallbacks?,
    ) {
        when (scenario) {
            WebViewScenario.RICH_DESCRIPTION -> configureRichDescription(webView, onExternalUrl, jsBridgeCallbacks)
            WebViewScenario.BULLETIN -> configureBulletin(webView, onExternalUrl, bulletinJsBridgeCallbacks)
            WebViewScenario.PRE_DOWNLOAD -> configurePreDownload(webView, onDownloadIntercepted, onExternalUrl)
            WebViewScenario.UGC_COMMENT -> configureUgcComment(webView, onExternalUrl, ugcChildWindowCallbacks, ugcJsBridgeCallbacks)
        }
    }

    // ── Scenario 1: Rich-text description / source announcement ───

    @SuppressLint("SetJavaScriptEnabled")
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

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureBulletin(
        webView: WebView,
        onExternalUrl: ((String) -> Unit)?,
        bulletinJsBridgeCallbacks: BulletinJsBridgeCallbacks?,
    ) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, false)
        }

        if (bulletinJsBridgeCallbacks != null) {
            webView.addJavascriptInterface(object {
                @JavascriptInterface
                fun onBulletinReady(localesJson: String, currentLocale: String) {
                    bulletinJsBridgeCallbacks.onBulletinReady(localesJson, currentLocale)
                }
            }, "bcs")
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return handleExternalSchemeIfNeeded(request.url.toString(), onExternalUrl)
            }
        }

        // target="_blank" links are routed here; open them in the system browser.
        webView.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView, isDialog: Boolean,
                isUserGesture: Boolean, resultMsg: android.os.Message,
            ): Boolean {
                val url = view.hitTestResult.extra
                if (!url.isNullOrBlank()) {
                    onExternalUrl?.invoke(url)
                }
                return false
            }
        }
    }

    // ── Scenario 3: Pre-download (source choose / guided / autoOpen) ──

    @SuppressLint("SetJavaScriptEnabled")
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

                // Non-web schemes (mailto:, tel:, etc.)
                if (handleExternalSchemeIfNeeded(url, onExternalUrl)) return true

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

            @SuppressLint("WebViewClientOnReceivedSslError")
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                val host = error.url?.toUri()?.host ?: ""
                if (IpLiteralUtils.isIpLiteral(host)) {
                    handler.proceed()
                } else {
                    handler.cancel()
                }
            }
        }

        // DownloadListener for file downloads triggered by the page
        webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, contentLength ->
            val cookie = CookieManager.getInstance().getCookie(url)
            onDownloadIntercepted?.onIntercepted(
                url = url, cookie = cookie,
                referer = webView.url, userAgent = userAgent,
            )
        }
    }

    // ── Scenario 4: UGC comment section ───────────────────────────

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureUgcComment(
        webView: WebView,
        onExternalUrl: ((String) -> Unit)?,
        childWindowCallbacks: UgcChildWindowCallbacks?,
        ugcJsBridgeCallbacks: UgcJsBridgeCallbacks?,
    ) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        if (ugcJsBridgeCallbacks != null) {
            webView.addJavascriptInterface(object {
                @JavascriptInterface
                fun onThirdPartyAds(hasAds: Boolean) {
                    ugcJsBridgeCallbacks.onThirdPartyAds(hasAds)
                }
            }, "bcs")
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return handleExternalSchemeIfNeeded(request.url.toString(), onExternalUrl)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView, isDialog: Boolean,
                isUserGesture: Boolean, resultMsg: android.os.Message,
            ): Boolean {
                if (childWindowCallbacks == null) return false
                val child = WebView(view.context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.setSupportMultipleWindows(true)
                    // Use plain system UA for 3rd-party OAuth (§5.3)
                    settings.userAgentString = uaProvider.getBaseWebUserAgent()
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = WebViewClient()
                    webChromeClient = object : WebChromeClient() {
                        override fun onCloseWindow(window: WebView) {
                            childWindowCallbacks.onChildWindowClosed(window)
                        }
                    }
                }
                val transport = resultMsg.obj as WebView.WebViewTransport
                transport.webView = child
                resultMsg.sendToTarget()
                childWindowCallbacks.onChildWindowCreated(child)
                return true
            }

            override fun onCloseWindow(window: WebView) {
                childWindowCallbacks?.onChildWindowClosed(window)
            }
        }
    }
}

/**
 * Keeps a WebView on the light scheme. The app theme disables Force Dark, and
 * this repeats that on the view: a parent that still allows Force Dark would
 * otherwise darken the page, and [WebSettingsCompat.setAlgorithmicDarkeningAllowed]
 * is ignored while Force Dark is active.
 *
 * An empty document — the gap before the first byte, and every hop of a 302 —
 * otherwise clears to black when the device night mode is on. [WebView.setBackgroundColor]
 * is the color Chromium uses until the page paints its own background.
 *
 * Safe to call before [WebSettings] are customised, and again from
 * `onPageStarted`. Pages that do not go through [WebViewConfigurator] must
 * call this themselves.
 */
private val WEB_SCHEMES = setOf("http", "https", "about", "data", "javascript", "blob")

fun WebView.enforceLightContent() {
    setBackgroundColor(Color.WHITE)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        isForceDarkAllowed = false
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
        WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false)
    }
}
