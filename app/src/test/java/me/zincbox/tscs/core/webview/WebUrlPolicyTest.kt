package me.zincbox.tscs.core.webview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebUrlPolicyTest {

    @Test
    fun `browser schemes stay in the WebView`() {
        listOf(
            "https://example.com/page",
            "http://example.com/page",
            "about:blank",
            "data:text/plain,hello",
            "javascript:void(0)",
            "blob:https://example.com/id",
        ).forEach { url ->
            assertEquals(url, WebUrlAction.LOAD, classifyWebUrl(url))
        }
    }

    @Test
    fun `download hint is recognized on browser and bcs URLs`() {
        assertEquals(
            WebUrlAction.DOWNLOAD_HINT,
            classifyWebUrl("https://example.com/file.zip?bcs_hint_start_download=1"),
        )
        assertEquals(
            WebUrlAction.DOWNLOAD_HINT,
            classifyWebUrl("bcs://anything/bcs_hint_start_download"),
        )
    }

    @Test
    fun `continue endpoint requires the exact application owned path`() {
        assertEquals(WebUrlAction.CONTINUE_DOWNLOAD, classifyWebUrl(DOWNLOAD_CONTINUE_URL))
        assertEquals(
            WebUrlAction.CONTINUE_DOWNLOAD,
            classifyWebUrl("HSROUTES:///ui/download/continue"),
        )
        listOf(
            "hsroutes://ui/download/continue",
            "hsroutes:///UI/download/continue",
            "hsroutes:///ui/download/continue/",
            "hsroutes:///ui/download/continue?from=page",
            "hsroutes:///ui/download/continue#done",
            "hsroutes:///packages/line",
        ).forEach { url ->
            assertEquals(url, WebUrlAction.LOAD, classifyWebUrl(url))
        }
    }

    @Test
    fun `unknown bcs and hsroutes URLs are never external`() {
        // The legacy bcs://startDownload protocol was never implemented and is no longer
        // special-cased; like other unknown bcs URLs it is left to load (and never external).
        assertEquals(WebUrlAction.LOAD, classifyWebUrl("bcs://startDownload"))
        assertEquals(WebUrlAction.LOAD, classifyWebUrl("bcs://startDownload?extra=1"))
        assertEquals(WebUrlAction.LOAD, classifyWebUrl("bcs://somethingElse"))
        assertEquals(WebUrlAction.LOAD, classifyWebUrl("bcs://unknown"))
        assertEquals(WebUrlAction.LOAD, classifyWebUrl("hsroutes:///unknown"))
        assertFalse(isAppInternalScheme("https://example.com"))
        assertTrue(isAppInternalScheme("bcs://unknown"))
        assertTrue(isAppInternalScheme("HSROUTES:///packages/line"))
    }

    @Test
    fun `non internal schemes are external`() {
        listOf(
            "mailto:user@example.com",
            "tel:12345",
            "geo:0,0",
            "weixin://dl/chat",
            "intent:#Intent;action=android.intent.action.VIEW;end",
        ).forEach { url ->
            assertEquals(url, WebUrlAction.EXTERNAL, classifyWebUrl(url))
        }
    }

    @Test
    fun `missing or malformed scheme is ignored`() {
        assertEquals(WebUrlAction.LOAD, classifyWebUrl(""))
        assertEquals(WebUrlAction.LOAD, classifyWebUrl("example.com/path"))
        assertEquals(WebUrlAction.LOAD, classifyWebUrl("not a url"))
    }
}
