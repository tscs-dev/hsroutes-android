package me.zincbox.tscs.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.data.cache.CatalogSnapshotCache
import me.zincbox.tscs.data.dto.CatalogPackageDto
import me.zincbox.tscs.data.dto.CatalogResponse
import me.zincbox.tscs.data.dto.ClientRuleDto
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

internal fun isCatalogProtocolTooNew(version: String?): Boolean {
    if (version.isNullOrBlank()) return false
    return try {
        Version(version) > Version(SourceDiscoveryService.CLIENT_PROTOCOL_VERSION)
    } catch (_: Exception) {
        false // 保持现有行为：无法解析的版本不拦截
    }
}

@Singleton
class CatalogRepository @Inject constructor(
    @CatalogHttpClient private val httpClient: OkHttpClient,
    private val snapshotCache: CatalogSnapshotCache,
    private val json: Json,
) {
    private val log = AppLog.logger<CatalogRepository>()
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
        var matched = false
        val lowerUuid = uuid.lowercase()
        for ((uuids, throttle1, notice1) in rules) {
            val matches = uuids.any { it == "*" || it.lowercase() == lowerUuid }
            if (matches) {
                throttle = throttle1
                notice = notice1.ifBlank { null }
                matched = true
            }
        }
        if (matched) {
            log.info("DevSpec matched: throttle={} hasNotice={}", throttle, notice != null)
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
        data class Fresh(val response: CatalogResponse) : SyncResult()
        data class NotModified(val cachedResponse: CatalogResponse?) : SyncResult()
        data class ProtocolTooNew(val protocolVersion: String) : SyncResult()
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
        log.debug("Request to {} (ETag: {})", requestUrl, cachedEtag ?: "none")

        try {
            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                when (response.code) {
                    304 -> {
                        val cached = snapshotCache.readSnapshot()
                        when {
                            cached == null -> {
                                val msg = "HTTP 304 with no cached catalog"
                                log.error("Sync failed: {}", msg)
                                SyncResult.Error(msg)
                            }
                            isCatalogProtocolTooNew(cached.protocolVersion) -> {
                                log.error(
                                    "Cached catalog protocol {} exceeds client support ({})",
                                    cached.protocolVersion, SourceDiscoveryService.CLIENT_PROTOCOL_VERSION,
                                )
                                SyncResult.ProtocolTooNew(cached.protocolVersion)
                            }
                            else -> {
                                updateCatalog(cached, isOffline = false)
                                log.debug("Cache hit: {} packages, {} uploaders", cached.packages.size, cached.uploaders.size)
                                SyncResult.NotModified(cached)
                            }
                        }
                    }
                    200 -> {
                        val body = response.body.string()
                        val catalog = json.decodeFromString<CatalogResponse>(body)
                        if (isCatalogProtocolTooNew(catalog.protocolVersion)) {
                            log.error(
                                "Catalog protocol {} exceeds client support ({})",
                                catalog.protocolVersion, SourceDiscoveryService.CLIENT_PROTOCOL_VERSION,
                            )
                            SyncResult.ProtocolTooNew(catalog.protocolVersion)
                        } else {
                            val etag = response.header("ETag")
                            updateCatalog(catalog, isOffline = false)
                            snapshotCache.writeSnapshot(catalog, etag)
                            log.debug(
                                "New catalog: {} packages, {} uploaders, ETag={}",
                                catalog.packages.size, catalog.uploaders.size, etag,
                            )
                            SyncResult.Fresh(catalog)
                        }
                    }
                    else -> {
                        val msg = "HTTP ${response.code}: ${response.message}"
                        val cause = RuntimeException(msg)
                        log.error("Sync failed: {}", msg, cause)
                        SyncResult.Error(msg, cause)
                    }
                }
            }
        } catch (e: Exception) {
            val msg = "${e.javaClass.simpleName}: ${e.message}"
            log.error("Sync error: {}", msg, e)
            SyncResult.Error(msg, e)
        }
    }

    /** Loads the offline snapshot into memory (for "enter offline" fallback). */
    suspend fun loadOfflineSnapshot(uuid: String? = null): Boolean {
        val cached = snapshotCache.readSnapshot()
        if (cached == null) {
            log.warn("Offline snapshot unavailable")
            return false
        }
        if (isCatalogProtocolTooNew(cached.protocolVersion)) {
            log.warn(
                "Offline snapshot protocol {} exceeds client support ({})",
                cached.protocolVersion, SourceDiscoveryService.CLIENT_PROTOCOL_VERSION,
            )
            return false
        }
        val devSpec = if (uuid != null) resolveClientRules(cached.clientRules, uuid) else null
        updateCatalog(cached, isOffline = true, devSpec = devSpec)
        log.info("Offline mode: {} packages", cached.packages.size)
        return true
    }
}
