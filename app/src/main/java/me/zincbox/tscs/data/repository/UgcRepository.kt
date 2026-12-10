package me.zincbox.tscs.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.data.dto.UgcPopEntry
import me.zincbox.tscs.data.dto.UgcQueryResult
import me.zincbox.tscs.di.CatalogHttpClient
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * UGC (User-Generated Content) operations: popularity sequence,
 * view/download reporting, and stats querying.
 */
@Singleton
class UgcRepository @Inject constructor(
    @CatalogHttpClient private val httpClient: OkHttpClient,
    private val catalogRepository: CatalogRepository,
    private val identityManager: DeviceIdentityManager,
    private val json: Json,
) {
    suspend fun fetchPopSequence(): Result<List<UgcPopEntry>> = withContext(Dispatchers.IO) {
        val ugcUrl = catalogRepository.state.value.endpoints.ugcServer
            ?: return@withContext Result.failure(IllegalStateException("No UGC server"))
        try {
            val body = fetchString("$ugcUrl?act=popseq2")
            val entries = json.decodeFromString<List<UgcPopEntry>>(body)
            Result.success(entries)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun reportView(packId: String, version: String, authorEmail: String) {
        runAction(packId, version, authorEmail, "view")
    }

    suspend fun reportDownload(packId: String, version: String, authorEmail: String) {
        runAction(packId, version, authorEmail, "download")
    }

    suspend fun queryStats(
        packId: String,
        version: String,
        authorEmail: String,
    ): Result<UgcQueryResult> = withContext(Dispatchers.IO) {
        val url = buildUrl(packId, version, authorEmail, "query")
            ?: return@withContext Result.failure(IllegalStateException("No UGC server"))
        try {
            val body = fetchString(url)
            Result.success(json.decodeFromString<UgcQueryResult>(body))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Returns the full UGC web URL (no act param) for WebView rendering. */
    fun buildUgcWebUrl(packId: String, version: String, authorEmail: String): String? =
        buildUrl(packId, version, authorEmail, action = null)

    // ── Internal ──────────────────────────────────────────────────

    private suspend fun runAction(
        packId: String,
        version: String,
        authorEmail: String,
        action: String,
    ) = withContext(Dispatchers.IO) {
        val url = buildUrl(packId, version, authorEmail, action) ?: return@withContext
        try {
            fetchString(url)
        } catch (_: Exception) {
            // Fire-and-forget
        }
    }

    private fun buildUrl(
        packId: String,
        version: String,
        authorEmail: String,
        action: String?,
    ): String? {
        val ugcUrl = catalogRepository.state.value.endpoints.ugcServer ?: return null
        val uuid = identityManager.currentUuid.value
        val base = "$ugcUrl?pkg=${enc(packId)}&ver=${enc(version)}&author=${enc(authorEmail)}&uuid=${enc(uuid)}"
        return if (action != null) "$base&act=${enc(action)}" else base
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun fetchString(url: String): String {
        val request = Request.Builder().url(url).build()
        httpClient.newCall(request).execute().use { response ->
            return response.body?.string() ?: ""
        }
    }
}
