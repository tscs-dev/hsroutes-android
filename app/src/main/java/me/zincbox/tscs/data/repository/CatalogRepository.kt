package me.zincbox.tscs.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import me.zincbox.tscs.data.cache.CatalogSnapshotCache
import me.zincbox.tscs.data.dto.CatalogPackageDto
import me.zincbox.tscs.data.dto.CatalogResponse
import me.zincbox.tscs.data.dto.ClientRuleDto
import me.zincbox.tscs.data.dto.PackDetailResponse
import me.zincbox.tscs.data.dto.UgcPopEntry
import me.zincbox.tscs.data.dto.UploaderDto
import me.zincbox.tscs.di.CatalogHttpClient
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A non-critical warning produced during the Splash checklist.
 * Displayed as a banner on the Explore page so the user knows
 * a particular feature may not work.
 */
data class NonCriticalWarning(
    val messageResId: Int,
    val taskId: String,
)

/**
 * In-memory state store for the active source, catalog data, DevSpec,
 * and UGC popularity rankings. Exposed as [StateFlow] for reactive UI binding.
 */
data class CatalogState(
    val source: ActiveSource? = null,
    val endpoints: ServiceEndpoints = ServiceEndpoints(),
    val devSpec: DevSpec = DevSpec(),
    val uploaders: Map<String, UploaderDto> = emptyMap(),
    val packages: Map<String, CatalogPackageDto> = emptyMap(),
    val ugcPopRanks: List<UgcPopEntry> = emptyList(),
    val ugcPopMap: Map<String, UgcPopEntry> = emptyMap(),
    val isOfflineSnapshot: Boolean = false,
)

data class DevSpec(
    val throttleValue: Int = 0,
    val noticeRaw: String? = null,
)

@Singleton
class CatalogRepository @Inject constructor(
    @CatalogHttpClient private val httpClient: OkHttpClient,
    private val snapshotCache: CatalogSnapshotCache,
    private val json: Json,
    private val logger: me.zincbox.tscs.core.common.AppLogger,
) {
    private val _state = MutableStateFlow(CatalogState())
    val state: StateFlow<CatalogState> = _state.asStateFlow()

    private val _nonCriticalWarnings = MutableStateFlow<List<NonCriticalWarning>>(emptyList())
    val nonCriticalWarnings: StateFlow<List<NonCriticalWarning>> = _nonCriticalWarnings.asStateFlow()

    fun setNonCriticalWarnings(warnings: List<NonCriticalWarning>) {
        _nonCriticalWarnings.value = warnings
    }

    @Suppress("unused")
    fun clearNonCriticalWarnings() {
        _nonCriticalWarnings.value = emptyList()
    }

    fun updateFromDiscovery(result: SourceDiscoveryResult) {
        _state.update { it.copy(source = result.activeSource, endpoints = result.endpoints) }
    }

    fun updateCatalog(response: CatalogResponse, isOffline: Boolean, devSpec: DevSpec? = null) {
        _state.update {
            it.copy(
                uploaders = response.uploaders.associateBy { u -> u.email },
                packages = response.packages.associateBy { p -> p.identifier },
                isOfflineSnapshot = isOffline,
                devSpec = devSpec ?: it.devSpec,
            )
        }
    }

    fun updateDevSpec(devSpec: DevSpec) {
        _state.update { it.copy(devSpec = devSpec) }
    }

    /**
     * Resolves [ClientRuleDto] list into a [DevSpec] using last-match-wins semantics.
     * A rule matches if its `uuids` contains `"*"` or the client's own [uuid].
     */
    fun resolveClientRules(rules: List<ClientRuleDto>, uuid: String): DevSpec {
        var throttle = 0
        var notice: String? = null
        val lowerUuid = uuid.lowercase()
        for ((uuids, throttle1, notice1) in rules) {
            val matches = uuids.any { it == "*" || it.lowercase() == lowerUuid }
            if (matches) {
                throttle = throttle1
                notice = notice1.ifBlank { null }
            }
        }
        return DevSpec(throttleValue = throttle, noticeRaw = notice)
    }

    fun updateUgcPopRanks(ranks: List<UgcPopEntry>) {
        _state.update {
            it.copy(
                ugcPopRanks = ranks,
                ugcPopMap = ranks.associateBy { e -> e.pkg },
            )
        }
    }

    // ── Catalog sync (ETag-based) ──────────────────────────────────

    sealed class SyncResult {
        data class Fresh(val response: CatalogResponse, val etag: String?) : SyncResult()
        data class NotModified(val cachedResponse: CatalogResponse?) : SyncResult()
        data class Error(val message: String, val cause: Throwable? = null) : SyncResult()
    }

    /**
     * Fetches `/v2/mobile/catalog` with conditional `If-None-Match`.
     * On 200: parses, updates in-memory state, and persists snapshot.
     * On 304: loads persisted snapshot into memory.
     */
    suspend fun syncCatalog(): SyncResult = withContext(Dispatchers.IO) {
        val apiUrl = _state.value.source?.apiUrl
            ?: return@withContext SyncResult.Error("No active source")

        val cachedEtag = snapshotCache.readEtag()
        val requestBuilder = Request.Builder()
            .url("$apiUrl/v2/mobile/catalog")
        if (cachedEtag != null) {
            requestBuilder.header("If-None-Match", cachedEtag)
        }

        val requestUrl = "$apiUrl/v2/mobile/catalog"
        logger.info(TAG, "Request to $requestUrl (ETag: ${cachedEtag ?: "none"})")

        try {
            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                logger.info(TAG, "Got HTTP ${response.code}")
                when (response.code) {
                    304 -> {
                        val cached = snapshotCache.readSnapshot()
                        if (cached != null) {
                            updateCatalog(cached, isOffline = false)
                            logger.info(TAG, "Cache hit: ${cached.packages.size} packages, ${cached.uploaders.size} uploaders")
                        }
                        SyncResult.NotModified(cached)
                    }
                    200 -> {
                        val body = response.body.string()
                        val catalog = json.decodeFromString<CatalogResponse>(body)
                        val etag = response.header("ETag")
                        updateCatalog(catalog, isOffline = false)
                        snapshotCache.writeSnapshot(catalog, etag)
                        logger.info(TAG, "New catalog: ${catalog.packages.size} packages, ${catalog.uploaders.size} uploaders, ETag=$etag")
                        SyncResult.Fresh(catalog, etag)
                    }
                    else -> {
                        val msg = "HTTP ${response.code}: ${response.message}"
                        logger.error(TAG, "Sync failed: $msg")
                        SyncResult.Error(msg, RuntimeException(msg))
                    }
                }
            }
        } catch (e: Exception) {
            val msg = "${e.javaClass.simpleName}: ${e.message}"
            logger.error(TAG, "Sync error: $msg")
            SyncResult.Error(msg, e)
        }
    }

    /**
     * Fetches full pack detail from `/v2/mobile/packages/:identifier`.
     * Returns the parsed [PackDetailResponse] or an error.
     */
    suspend fun fetchPackDetail(identifier: String): Result<PackDetailResponse> =
        withContext(Dispatchers.IO) {
            val apiUrl = _state.value.source?.apiUrl
                ?: return@withContext Result.failure(IllegalStateException("No active source"))
            try {
                val request = Request.Builder()
                    .url("$apiUrl/v2/mobile/packages/$identifier")
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body.string()
                        Result.success(json.decodeFromString<PackDetailResponse>(body))
                    } else {
                        Result.failure(RuntimeException("HTTP ${response.code}"))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /** Loads the offline snapshot into memory (for "enter offline" fallback). */
    suspend fun loadOfflineSnapshot(uuid: String? = null): Boolean {
        val cached = snapshotCache.readSnapshot() ?: return false
        val devSpec = if (uuid != null) resolveClientRules(cached.clientRules, uuid) else null
        updateCatalog(cached, isOffline = true, devSpec = devSpec)
        logger.info(TAG, "Offline mode: ${cached.packages.size} packages")
        return true
    }

    companion object {
        private const val TAG = "Catalog"
    }
}
