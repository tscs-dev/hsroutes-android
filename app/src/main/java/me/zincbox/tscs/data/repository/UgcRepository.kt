package me.zincbox.tscs.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.data.dto.UgcPopEntry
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
    private val log = AppLog.logger<UgcRepository>()

    suspend fun fetchPopSequence(): Result<List<UgcPopEntry>> = withContext(Dispatchers.IO) {
        val ugcUrl = catalogRepository.state.value.endpoints.ugcServer
            ?: run {
                log.debug("UGC popseq skipped: no UGC server")
                return@withContext Result.failure(IllegalStateException("No UGC server"))
            }
        try {
            val body = fetchString("$ugcUrl?act=popseq2")
            val entries = json.decodeFromString<List<UgcPopEntry>>(body)
            Result.success(entries)
        } catch (e: Exception) {
            log.warn("UGC popseq failed", e)
            Result.failure(e)
        }
    }

    suspend fun reportView(packId: String, version: String, authorEmail: String) {
        runAction(packId, version, authorEmail, "view")
    }

    suspend fun reportDownload(packId: String, version: String, authorEmail: String) {
        runAction(packId, version, authorEmail, "download")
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
        val url = buildUrl(packId, version, authorEmail, action)
        if (url == null) {
            log.debug("UGC {} skipped for pkg={}: no UGC server", action, packId)
            return@withContext
        }
        try {
            fetchString(url)
        } catch (e: Exception) {
            log.warn("UGC {} failed for pkg={} ver={}", action, packId, version, e)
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
            if (!response.isSuccessful) {
                throw RuntimeException("HTTP ${response.code}: ${response.message}")
            }
            return response.body.string()
        }
    }
}
