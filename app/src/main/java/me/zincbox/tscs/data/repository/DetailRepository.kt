package me.zincbox.tscs.data.repository

import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import me.zincbox.tscs.data.dto.PackDetailResponse
import me.zincbox.tscs.data.dto.UploaderDetailResponse
import me.zincbox.tscs.di.CatalogHttpClient
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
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

    /**
     * Fetches full pack detail from `GET /v2/mobile/packages/:identifier`.
     * Returns a cached result when available.
     */
    suspend fun fetchPackDetail(identifier: String): Result<PackDetailResponse> =
        withContext(Dispatchers.IO) {
            packDetailCache.get(identifier)?.let { return@withContext Result.success(it) }

            val apiUrl = catalogRepository.state.value.source?.apiUrl
                ?: return@withContext Result.failure(IllegalStateException("No active source"))

            try {
                val request = Request.Builder()
                    .url("$apiUrl/v2/mobile/packages/$identifier")
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            RuntimeException("HTTP ${response.code}")
                        )
                    }
                    val detail = json.decodeFromString<PackDetailResponse>(response.body.string())
                    packDetailCache.put(identifier, detail)
                    Result.success(detail)
                }
            } catch (e: Exception) {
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
                ?: return@withContext Result.failure(IllegalStateException("No active source"))

            val encoded = URLEncoder.encode(email, "UTF-8")
            try {
                val request = Request.Builder()
                    .url("$apiUrl/v2/mobile/uploaders/$encoded")
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            RuntimeException("HTTP ${response.code}")
                        )
                    }
                    val detail = json.decodeFromString<UploaderDetailResponse>(response.body.string())
                    uploaderDetailCache.put(email, detail)
                    Result.success(detail)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun clearCache() {
        packDetailCache.evictAll()
        uploaderDetailCache.evictAll()
    }
}
