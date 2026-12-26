package me.zincbox.tscs.ui.bulletin

import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebView
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.zincbox.tscs.core.common.normalizeExternalUrl
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.webview.BulletinJsBridgeCallbacks
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.core.webview.WebViewScenario
import javax.inject.Inject

data class BulletinLocalesPayload(
    val localesJson: String,
    val currentLocale: String,
)

class BulletinWebViewHolder @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val configurator: WebViewConfigurator,
) {
    private val log = AppLog.logger<BulletinWebViewHolder>()
    private var contextWrapper: MutableContextWrapper? = null
    private var webView: WebView? = null
    private var loadedUrl: String? = null
    private var warmupScheduled = false
    private var isDestroyed = false

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _canGoBack = MutableStateFlow(false)
    val canGoBack: StateFlow<Boolean> = _canGoBack.asStateFlow()

    private val _locales = MutableStateFlow<BulletinLocalesPayload?>(null)
    val locales: StateFlow<BulletinLocalesPayload?> = _locales.asStateFlow()

    /** 主线程空闲时预热 Chromium 内核 */
    fun warmUpOnIdle() {
        if (isDestroyed || webView != null || warmupScheduled) return
        warmupScheduled = true
        Looper.getMainLooper().queue.addIdleHandler {
            warmupScheduled = false
            if (!isDestroyed) {
                ensureWebView()
            }
            false
        }
    }

    /** 拿到 homepageUrl 后提前加载（同 URL 不重复加载） */
    fun preload(url: String?) {
        if (isDestroyed || url.isNullOrBlank()) return
        val view = ensureWebView()
        if (loadedUrl == url) return
        loadedUrl = url
        _isLoading.value = true
        _locales.value = null
        log.info("Preload bulletin: {}", url)
        view.loadUrl(url, configurator.buildExtraHeaders())
    }

    /** BulletinScreen 挂载时获取并绑定当前界面 Context */
    fun acquire(hostContext: Context, url: String): WebView {
        val view = ensureWebView()
        (view.parent as? ViewGroup)?.removeView(view)
        contextWrapper?.baseContext = hostContext
        view.onResume()
        if (loadedUrl != url) {
            preload(url)
        }
        return view
    }

    /**
     * 仅当 WebView 仍然属于该 container 时才解绑，
     * 防止横竖屏同帧重建时，旧界面的 onRelease 误拆新界面的 WebView。
     */
    fun release(view: WebView, container: ViewGroup) {
        if (view.parent !== container) return
        view.setOnScrollChangeListener(null)
        view.onPause()
        container.removeView(view)
        contextWrapper?.baseContext = appContext
    }

    /** 全量重载或切换源时调用（可继续复用） */
    fun reset() {
        releaseInternal()
        loadedUrl = null
        _isLoading.value = true
        _canGoBack.value = false
        _locales.value = null
    }

    /** Activity 真正退出时在 MainViewModel.onCleared() 调用 */
    fun destroy() {
        isDestroyed = true
        releaseInternal()
    }

    private fun releaseInternal() {
        webView?.apply {
            setOnScrollChangeListener(null)
            (parent as? ViewGroup)?.removeView(this)
            stopLoading()
            destroy()
        }
        webView = null
        contextWrapper = null
    }

    private fun ensureWebView(): WebView {
        webView?.let { return it }

        val wrapper = MutableContextWrapper(appContext)
        contextWrapper = wrapper

        return WebView(wrapper).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            configurator.configure(
                webView = this,
                scenario = WebViewScenario.BULLETIN,
                onExternalUrl = { url ->
                    val normalized = normalizeExternalUrl(url)
                    if (normalized != null) {
                        val ctx = contextWrapper ?: appContext
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, normalized.toUri()).apply {
                                if (ctx === appContext) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            ctx.startActivity(intent)
                        } catch (e: Exception) {
                            log.warn("Failed to open external URL: {}", normalized, e)
                        }
                    }
                },
                onPageFinished = {
                    _canGoBack.value = canGoBack()
                    _isLoading.value = false
                },
                onVisitedHistoryUpdated = { _, _ ->
                    _canGoBack.value = canGoBack()
                },
                onRenderProcessGone = { _ ->
                    // WebView already detached & destroyed by SafeWebViewClient
                    webView = null
                    contextWrapper = null
                    loadedUrl = null
                    _isLoading.value = false
                    _canGoBack.value = false
                    _locales.value = null
                },
                bulletinJsBridgeCallbacks = object : BulletinJsBridgeCallbacks {
                    override fun onBulletinReady(localesJson: String, currentLocale: String) {
                        log.debug("Bulletin JS bridge ready: currentLocale={}, localesJsonLength={}", currentLocale, localesJson.length)
                        _locales.value = BulletinLocalesPayload(localesJson, currentLocale)
                    }
                },
            )
        }.also { webView = it }
    }
}
