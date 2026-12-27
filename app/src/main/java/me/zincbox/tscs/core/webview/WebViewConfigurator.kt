package me.zincbox.tscs.core.webview

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.net.http.SslError
import android.os.Build
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.net.toUri
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import me.zincbox.tscs.BuildConfig
import me.zincbox.tscs.core.crypto.ChecksumSigner
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.core.log.AppLog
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
    private val log = AppLog.logger<WebViewConfigurator>()

    // ── Public API ─────────────────────────────────────────────────

    /**
     * Applies the security baseline and scenario-specific settings to [webView].
     *
     * For [WebViewScenario.PRE_DOWNLOAD], [onDownloadIntercepted] is supplied only for the
     * final guided/source-choice page; without it, download triggers are consumed without
     * enqueueing. [onContinueRequested] is supplied only for an `autoOpen` notice and is
     * invoked when the page navigates its main frame to [DOWNLOAD_CONTINUE_URL].
     */
    fun configure(
        webView: WebView,
        scenario: WebViewScenario,
        onDownloadIntercepted: OnDownloadIntercepted? = null,
        onContinueRequested: (() -> Unit)? = null,
        onExternalUrl: ((String) -> Unit)? = null,
        onRenderProcessGone: ((didCrash: Boolean) -> Unit)? = null,
        onPageStarted: ((url: String?) -> Unit)? = null,
        onPageFinished: ((url: String?) -> Unit)? = null,
        onVisitedHistoryUpdated: ((url: String?, isReload: Boolean) -> Unit)? = null,
        bulletinJsBridgeCallbacks: BulletinJsBridgeCallbacks? = null,
        ugcChildWindowCallbacks: UgcChildWindowCallbacks? = null,
        ugcJsBridgeCallbacks: UgcJsBridgeCallbacks? = null,
    ) {
        log.debug("WebView configured: scenario={}", scenario)
        val loggedRenderProcessGone: (Boolean) -> Unit = { didCrash ->
            log.warn("WebView render process gone: scenario={}, didCrash={}", scenario, didCrash)
            onRenderProcessGone?.invoke(didCrash)
        }
        val loggedPageFinished: (String?) -> Unit = { url ->
            log.debug("WebView page finished: scenario={}, url={}", scenario, url)
            onPageFinished?.invoke(url)
        }
        applySecurityBaseline(webView)
        applyScenarioSettings(
            webView, scenario, onDownloadIntercepted, onContinueRequested, onExternalUrl,
            loggedRenderProcessGone, onPageStarted, loggedPageFinished, onVisitedHistoryUpdated,
            bulletinJsBridgeCallbacks, ugcChildWindowCallbacks, ugcJsBridgeCallbacks,
        )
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
     * Returns `true` (and routes to [onExternalUrl]) only for an external scheme such as
     * `mailto:`, `tel:`, `geo:`, `sms:`. Browser-owned URLs and app-internal `bcs`/`hsroutes`
     * URLs never leave the WebView through this helper.
     */
    private fun handleExternalSchemeIfNeeded(
        url: String,
        onExternalUrl: ((String) -> Unit)?,
    ): Boolean {
        if (classifyWebUrl(url) != WebUrlAction.EXTERNAL) return false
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

    // ── SafeWebViewClient base ────────────────────────────────────

    /**
     * Base [WebViewClient] that handles [onRenderProcessGone] (detach + destroy +
     * callback) and dispatches page lifecycle events.  Every scenario-specific
     * client should extend this class instead of bare [WebViewClient].
     */
    private open class SafeWebViewClient(
        private val onRenderProcessGone: ((Boolean) -> Unit)?,
        private val onPageStartedCallback: ((String?) -> Unit)?,
        private val onPageFinishedCallback: ((String?) -> Unit)?,
        private val onVisitedHistoryCallback: ((String?, Boolean) -> Unit)?,
    ) : WebViewClient() {

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
            onRenderProcessGone?.invoke(detail.didCrash())
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            view.enforceLightContent()
            onPageStartedCallback?.invoke(url)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            onPageFinishedCallback?.invoke(url)
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            onVisitedHistoryCallback?.invoke(url, isReload)
        }
    }

    // ── Per-scenario ───────────────────────────────────────────────

    private fun applyScenarioSettings(
        webView: WebView,
        scenario: WebViewScenario,
        onDownloadIntercepted: OnDownloadIntercepted?,
        onContinueRequested: (() -> Unit)?,
        onExternalUrl: ((String) -> Unit)?,
        onRenderProcessGone: ((Boolean) -> Unit)?,
        onPageStarted: ((String?) -> Unit)?,
        onPageFinished: ((String?) -> Unit)?,
        onVisitedHistoryUpdated: ((String?, Boolean) -> Unit)?,
        bulletinJsBridgeCallbacks: BulletinJsBridgeCallbacks?,
        ugcChildWindowCallbacks: UgcChildWindowCallbacks?,
        ugcJsBridgeCallbacks: UgcJsBridgeCallbacks?,
    ) {
        when (scenario) {
            WebViewScenario.BULLETIN -> configureBulletin(
                webView, onExternalUrl, onRenderProcessGone,
                onPageStarted, onPageFinished, onVisitedHistoryUpdated,
                bulletinJsBridgeCallbacks,
            )
            WebViewScenario.PRE_DOWNLOAD -> configurePreDownload(
                webView, onDownloadIntercepted, onContinueRequested, onExternalUrl,
                onRenderProcessGone, onPageStarted, onPageFinished, onVisitedHistoryUpdated,
            )
            WebViewScenario.UGC_COMMENT -> configureUgcComment(
                webView, onExternalUrl, onRenderProcessGone,
                onPageStarted, onPageFinished, onVisitedHistoryUpdated,
                ugcChildWindowCallbacks, ugcJsBridgeCallbacks,
            )
        }
    }

    // ── Scenario 1: Bulletin homepage ──────────────────────────────

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureBulletin(
        webView: WebView,
        onExternalUrl: ((String) -> Unit)?,
        onRenderProcessGone: ((Boolean) -> Unit)?,
        onPageStarted: ((String?) -> Unit)?,
        onPageFinished: ((String?) -> Unit)?,
        onVisitedHistoryUpdated: ((String?, Boolean) -> Unit)?,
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
                @Suppress("unused")
                fun onBulletinReady(localesJson: String, currentLocale: String) {
                    bulletinJsBridgeCallbacks.onBulletinReady(localesJson, currentLocale)
                }
            }, "bcs")
        }

        webView.webViewClient = object : SafeWebViewClient(
            onRenderProcessGone, onPageStarted, onPageFinished, onVisitedHistoryUpdated,
        ) {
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
                if (!url.isNullOrBlank() && !isAppInternalScheme(url)) {
                    onExternalUrl?.invoke(url)
                }
                return false
            }
        }
    }

    // ── Scenario 2: Pre-download (source choose / guided / autoOpen) ──

    @SuppressLint("SetJavaScriptEnabled")
    private fun configurePreDownload(
        webView: WebView,
        onDownloadIntercepted: OnDownloadIntercepted?,
        onContinueRequested: (() -> Unit)?,
        onExternalUrl: ((String) -> Unit)?,
        onRenderProcessGone: ((Boolean) -> Unit)?,
        onPageStarted: ((String?) -> Unit)?,
        onPageFinished: ((String?) -> Unit)?,
        onVisitedHistoryUpdated: ((String?, Boolean) -> Unit)?,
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

        webView.webViewClient = object : SafeWebViewClient(
            onRenderProcessGone, onPageStarted, onPageFinished, onVisitedHistoryUpdated,
        ) {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()

                return when (classifyWebUrl(url)) {
                    WebUrlAction.EXTERNAL -> {
                        onExternalUrl?.invoke(url)
                        true
                    }

                    WebUrlAction.START_DOWNLOAD -> {
                        onDownloadIntercepted?.onIntercepted(
                            url = "", cookie = null,
                            referer = view.url, userAgent = null,
                        )
                        true
                    }

                    WebUrlAction.DOWNLOAD_HINT -> {
                        val cookie = CookieManager.getInstance().getCookie(url)
                        onDownloadIntercepted?.onIntercepted(
                            url = url, cookie = cookie,
                            referer = view.url, userAgent = null,
                        )
                        true
                    }

                    WebUrlAction.CONTINUE_DOWNLOAD -> {
                        if (request.isForMainFrame) {
                            onContinueRequested?.invoke()
                        }
                        true
                    }

                    WebUrlAction.LOAD -> false
                }
            }

            @SuppressLint("WebViewClientOnReceivedSslError")
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                val host = error.url?.toUri()?.host ?: ""
                val onlyHostnameMismatch = error.hasError(SslError.SSL_IDMISMATCH) &&
                    !error.hasError(SslError.SSL_UNTRUSTED) &&
                    !error.hasError(SslError.SSL_EXPIRED) &&
                    !error.hasError(SslError.SSL_NOTYETVALID) &&
                    !error.hasError(SslError.SSL_DATE_INVALID) &&
                    !error.hasError(SslError.SSL_INVALID)
                if (IpLiteralUtils.isIpLiteral(host) && onlyHostnameMismatch) {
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

    // ── Scenario 3: UGC comment section ───────────────────────────

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureUgcComment(
        webView: WebView,
        onExternalUrl: ((String) -> Unit)?,
        onRenderProcessGone: ((Boolean) -> Unit)?,
        onPageStarted: ((String?) -> Unit)?,
        onPageFinished: ((String?) -> Unit)?,
        onVisitedHistoryUpdated: ((String?, Boolean) -> Unit)?,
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
                @Suppress("unused")
                fun onThirdPartyAds(hasAds: Boolean) {
                    ugcJsBridgeCallbacks.onThirdPartyAds(hasAds)
                }
            }, "bcs")
        }

        webView.webViewClient = object : SafeWebViewClient(
            onRenderProcessGone, onPageStarted, onPageFinished, onVisitedHistoryUpdated,
        ) {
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
                    applySecurityBaseline(this)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.setSupportMultipleWindows(true)
                    // Use plain system UA for 3rd-party OAuth (§5.3)
                    settings.userAgentString = uaProvider.getBaseWebUserAgent()
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onRenderProcessGone(
                            view: WebView,
                            detail: RenderProcessGoneDetail,
                        ): Boolean {
                            log.warn("WebView child render process gone: didCrash={}", detail.didCrash())
                            childWindowCallbacks.onChildWindowClosed(view)
                            return true
                        }
                    }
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
 * Safe to call before [android.webkit.WebSettings] are customised, and again from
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
