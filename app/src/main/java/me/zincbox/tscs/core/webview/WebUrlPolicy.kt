package me.zincbox.tscs.core.webview

/**
 * In-app URL consumed by an `autoOpen` notice to confirm reading and continue the download
 * flow. It is handled only inside the pre-download WebView and is never dispatched to the OS.
 */
private const val DOWNLOAD_CONTINUE_PATH = "///ui/download/continue"
internal const val DOWNLOAD_CONTINUE_URL = "hsroutes:$DOWNLOAD_CONTINUE_PATH"

private const val DOWNLOAD_HINT_MARKER = "bcs_hint_start_download"

/** Browser-owned schemes that must stay inside the WebView, never dispatched to an external app. */
private val BROWSER_SCHEMES = setOf("http", "https", "about", "data", "javascript", "blob")

/** App-internal schemes that must stay inside the WebView, never dispatched to an external app. */
private val APP_INTERNAL_SCHEMES = setOf("bcs", "hsroutes")

/** The action the pre-download WebView should take for a navigation URL. */
internal enum class WebUrlAction {
    /** Load normally in the WebView. */
    LOAD,

    /** Dispatch to the external-URL handler. */
    EXTERNAL,

    /** A downloaded-triggering protocol handled by the current pre-download page. */
    START_DOWNLOAD,

    /** A URL ending in the download hint protocol, handled by the current page. */
    DOWNLOAD_HINT,

    /** The notice-confirmation endpoint used by `autoOpen`. */
    CONTINUE_DOWNLOAD,
}

internal fun webUrlScheme(rawUrl: String): String? =
    SCHEME_REGEX.find(rawUrl.trim())?.groupValues?.get(1)?.lowercase()

/**
 * bcs and hsroutes are owned by the app. This narrower check is for `onCreateWindow`, where
 * ordinary web URLs are deliberately opened externally.
 */
internal fun isAppInternalScheme(rawUrl: String): Boolean =
    webUrlScheme(rawUrl) in APP_INTERNAL_SCHEMES

/**
 * Classifies a URL without Android framework dependencies so the scheme isolation and
 * protocol rules can be unit-tested on the JVM.
 */
internal fun classifyWebUrl(rawUrl: String): WebUrlAction {
    val url = rawUrl.trim()
    val scheme = webUrlScheme(url) ?: return WebUrlAction.LOAD

    return when (scheme) {
        in BROWSER_SCHEMES -> {
            if (url.contains(DOWNLOAD_HINT_MARKER)) {
                WebUrlAction.DOWNLOAD_HINT
            } else {
                WebUrlAction.LOAD
            }
        }

        "bcs" -> when {
            url.equals("bcs://startDownload", ignoreCase = true) -> WebUrlAction.START_DOWNLOAD
            url.contains(DOWNLOAD_HINT_MARKER) -> WebUrlAction.DOWNLOAD_HINT
            else -> WebUrlAction.LOAD
        }

        "hsroutes" -> {
            // Require the exact empty-authority path. Hosted, query-bearing, trailing-slash
            // and differently-cased path variants are not confirmation endpoints.
            val path = url.substringAfter(':', missingDelimiterValue = "")
            if (path == DOWNLOAD_CONTINUE_PATH) {
                WebUrlAction.CONTINUE_DOWNLOAD
            } else {
                WebUrlAction.LOAD
            }
        }

        else -> WebUrlAction.EXTERNAL
    }
}

private val SCHEME_REGEX = Regex("""^([A-Za-z][A-Za-z0-9+.-]*):""")
