package me.zincbox.tscs.core.network

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * Session-scoped [CookieJar] for the download HTTP client.
 *
 * Stores cookies received during multi-hop redirects (e.g. CDN dispatch)
 * so they are forwarded to the final download endpoint.
 */
class RedirectCookieJar : CookieJar {

    private val store = mutableListOf<Cookie>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        synchronized(store) { store.addAll(cookies) }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        synchronized(store) { store.filter { it.matches(url) } }

    fun clear() {
        synchronized(store) { store.clear() }
    }
}
