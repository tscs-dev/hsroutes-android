package me.zincbox.tscs.data.repository

import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.data.dto.PackDetailResponse
import me.zincbox.tscs.data.dto.UploaderDetailResponse
import me.zincbox.tscs.di.CatalogHttpClient
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fetches per-item detail data: pack detail (metadata + description)
 * and uploader detail. Results are held in LRU caches.
 */
@Singleton
class DetailRepository @Inject constructor(
    @CatalogHttpClient private val httpClient: OkHttpClient,
    private val catalogRepository: CatalogRepository,
    private val json: Json,
) {
    private val packDetailCache = LruCache<String, PackDetailResponse>(30)
    private val uploaderDetailCache = LruCache<String, UploaderDetailResponse>(20)
    private val log = AppLog.logger<DetailRepository>()

    /**
     * Fetches full pack detail from `GET /v2/mobile/packages/:identifier`.
     * Returns a cached result when available.
     */
    suspend fun fetchPackDetail(identifier: String): Result<PackDetailResponse> =
        withContext(Dispatchers.IO) {
            packDetailCache.get(identifier)?.let { return@withContext Result.success(it) }

            val apiUrl = catalogRepository.state.value.source?.apiUrl
                ?: run {
                    log.warn("Pack detail {} failed: no active source", identifier)
                    return@withContext Result.failure(IllegalStateException("No active source"))
                }

            try {
                val url = buildDetailUrl(apiUrl, "packages", identifier)
                    ?: return@withContext Result.failure(IllegalArgumentException("Invalid API URL"))
                val request = Request.Builder()
                    .url(url)
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        log.warn("Pack detail {} failed: HTTP {}", identifier, response.code)
                        return@withContext Result.failure(
                            RuntimeException("HTTP ${response.code}")
                        )
                    }
                    val detail = json.decodeFromString<PackDetailResponse>(response.body.string())
                    packDetailCache.put(identifier, detail)
                    Result.success(detail)
                }
            } catch (e: Exception) {
                log.warn("Pack detail {} error", identifier, e)
                Result.failure(e)
            }
        }

    /**
     * Fetches uploader detail from `GET /v2/mobile/uploaders/:email`.
     * Returns a cached result when available.
     */
    suspend fun fetchUploaderDetail(email: String): Result<UploaderDetailResponse> =
        withContext(Dispatchers.IO) {
            uploaderDetailCache.get(email)?.let { return@withContext Result.success(it) }

            val apiUrl = catalogRepository.state.value.source?.apiUrl
                ?: run {
                    log.warn("Uploader detail {} failed: no active source", email)
                    return@withContext Result.failure(IllegalStateException("No active source"))
                }

            try {
                val url = buildDetailUrl(apiUrl, "uploaders", email)
                    ?: return@withContext Result.failure(IllegalArgumentException("Invalid API URL"))
                val request = Request.Builder()
                    .url(url)
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        log.warn("Uploader detail {} failed: HTTP {}", email, response.code)
                        return@withContext Result.failure(
                            RuntimeException("HTTP ${response.code}")
                        )
                    }
                    val detail = json.decodeFromString<UploaderDetailResponse>(response.body.string())
                    uploaderDetailCache.put(email, detail)
                    Result.success(detail)
                }
            } catch (e: Exception) {
                log.warn("Uploader detail {} error", email, e)
                Result.failure(e)
            }
        }

    fun clearCache() {
        packDetailCache.evictAll()
        uploaderDetailCache.evictAll()
    }
}

/**
 * Builds a mobile API URL with the varying segment encoded as one complete path segment.
 * Using HttpUrl.addPathSegment avoids identifier characters such as `/`, `?`, `#` and `%`
 * changing the structure of the request path.
 */
internal fun buildDetailUrl(apiUrl: String, resource: String, identifier: String): HttpUrl? {
    val base = apiUrl.trimEnd('/').toHttpUrlOrNull() ?: return null
    return base.newBuilder()
        .addPathSegment("v2")
        .addPathSegment("mobile")
        .addPathSegment(resource)
        .addPathSegment(identifier)
        .build()
}
