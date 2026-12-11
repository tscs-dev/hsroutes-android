package me.zincbox.tscs.data.repository

import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zincbox.tscs.di.CatalogHttpClient
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fetches server-rendered HTML descriptions from `/v2/mobile/description`
 * and caches them in an in-memory LRU cache (up to 30 entries).
 */
@Singleton
class ContentRepository @Inject constructor(
    @CatalogHttpClient private val httpClient: OkHttpClient,
    private val catalogRepository: CatalogRepository,
) {
    private val cache = LruCache<String, String>(30)

    suspend fun fetchPackDescription(identifier: String): Result<String> =
        fetchDescription("pack", identifier)

    suspend fun fetchUploaderDescription(email: String): Result<String> =
        fetchDescription("uploader", email)

    private suspend fun fetchDescription(paramName: String, paramValue: String): Result<String> =
        withContext(Dispatchers.IO) {
            val cacheKey = "$paramName:$paramValue"
            cache.get(cacheKey)?.let { return@withContext Result.success(it) }

            val apiUrl = catalogRepository.state.value.source?.apiUrl
                ?: return@withContext Result.failure(IllegalStateException("No active source"))

            val encoded = URLEncoder.encode(paramValue, "UTF-8")
            val url = "$apiUrl/v2/mobile/description?$paramName=$encoded"

            try {
                val request = Request.Builder().url(url).build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            RuntimeException("HTTP ${response.code} for $url")
                        )
                    }
                    val html = response.body?.string() ?: ""
                    cache.put(cacheKey, html)
                    Result.success(html)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun clearCache() = cache.evictAll()

    companion object {
        /**
         * Wraps raw HTML from `/v2/mobile/description` with a full HTML document
         * including Material 3 theme-aware CSS. The document opts out of WebView
         * darkening with `color-scheme: only light`. The [cssBlock] should contain
         * background color, text color, link color, and responsive image rules
         * derived from the current Compose theme.
         */
        fun wrapWithThemeCss(rawHtml: String, cssBlock: String): String =
            """<!DOCTYPE html><html><head>
            <meta charset="utf-8">
            <meta name="color-scheme" content="only light">
            <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=3">
            <style>
            :root { color-scheme: only light; }
            $cssBlock
            </style>
            </head><body>$rawHtml</body></html>"""
    }
}
