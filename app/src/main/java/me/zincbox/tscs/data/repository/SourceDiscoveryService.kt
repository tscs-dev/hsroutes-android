package me.zincbox.tscs.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.common.LocaleText
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

// ── Result models ──────────────────────────────────────────────────

data class SourceDiscoveryResult(
    val activeSource: ActiveSource?,
    val endpoints: ServiceEndpoints,
    val protocolVersion: String?,
    val diagnosticLog: List<String>,
    /** Aggregated error when discovery fails (carries per-mirror suppressed exceptions). */
    val error: Throwable? = null,
    /** True when the remote protocol version exceeds client support. */
    val protocolTooNew: Boolean = false,
)

data class ActiveSource(
    val apiUrl: String,
    val name: LocaleText = LocaleText(),
    val apiType: String = "httpSimple",
)

data class ServiceEndpoints(
    val homepage: String? = null,
    val ugcServer: String? = null,
    val updateServer: String? = null,
    val telemetryServer: String? = null,
)

// ── Service ────────────────────────────────────────────────────────

/**
 * Resolves the single active source from `sources.json`, following the
 * "last Source wins" rule and supporting recursive `Type=Index` traversal
 * with cycle detection (max depth 5).
 */
@Singleton
class SourceDiscoveryService @Inject constructor(
    private val prefs: AppPreferencesDataSource,
    private val json: Json,
    private val logger: AppLogger,
) {
    suspend fun discoverSource(httpClient: OkHttpClient): SourceDiscoveryResult =
        withContext(Dispatchers.IO) {
            val log = mutableListOf<String>()
            val useIndex = prefs.useIndexServer.first()

            if (useIndex) {
                val mirrors = (prefs.indexServers.first()?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_INDEX_SERVERS)
                    .split(",")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                discoverViaIndex(httpClient, mirrors, log)
            } else {
                discoverDirect(httpClient, log)
            }
        }

    // ── Index-based discovery ──────────────────────────────────────

    private fun discoverViaIndex(
        httpClient: OkHttpClient,
        initialMirrors: List<String>,
        log: MutableList<String>,
    ): SourceDiscoveryResult {
        var activeSource: ActiveSource? = null
        var homepage: String? = null
        var ugcServer: String? = null
        var updateServer: String? = null
        var telemetryServer: String? = null
        var protocolVersion: String? = null
        var protocolTooNew = false

        val mirrorErrors = mutableListOf<Throwable>()
        val visitedUrls = mutableSetOf<String>()
        val queue = ArrayDeque<Pair<String, Int>>() // (url, depth)

        for (mirror in initialMirrors) {
            queue.addLast(mirror to 0)
        }

        while (queue.isNotEmpty()) {
            val (baseUrl, depth) = queue.removeFirst()
            if (depth > MAX_INDEX_DEPTH) continue
            val sourcesUrl = "$baseUrl/sources.json"
            if (!visitedUrls.add(sourcesUrl)) continue

            log.add("Fetching sources: $sourcesUrl")
            logger.info(TAG, "Fetching $sourcesUrl")

            val body = try {
                fetchString(httpClient, sourcesUrl)
            } catch (e: Exception) {
                log.add("  Failed: ${e.javaClass.simpleName}: ${e.message}")
                logger.warn(TAG, "Failed $sourcesUrl: ${e.message}")
                mirrorErrors.add(RuntimeException("$sourcesUrl", e))
                continue
            }

            try {
                val root = json.parseToJsonElement(body).jsonObject
                homepage = root.stringOrNull("Homepage") ?: homepage

                val servers = root["Servers"]?.jsonArray ?: continue
                for (entry in servers) {
                    val obj = entry.jsonObject
                    val type = obj.stringOrNull("Type") ?: continue
                    val apiUrl = obj.stringOrNull("APIURL") ?: ""

                    when (type) {
                        "Protocol" -> {
                            val ver = obj.stringOrNull("Version") ?: continue
                            protocolVersion = ver
                            log.add("  Protocol: $ver")
                            if (isProtocolTooNew(ver)) {
                                protocolTooNew = true
                                log.add("  ERROR: protocol $ver > client support ($CLIENT_PROTOCOL_VERSION)")
                                logger.error(TAG, "Protocol $ver exceeds client support ($CLIENT_PROTOCOL_VERSION)")
                            }
                        }
                        "Index" -> {
                            if (apiUrl.isNotBlank() && apiUrl !in visitedUrls && depth + 1 <= MAX_INDEX_DEPTH) {
                                queue.addLast(apiUrl to depth + 1)
                                log.add("  Index → $apiUrl (depth ${depth + 1})")
                            }
                        }
                        "Source" -> {
                            activeSource = ActiveSource(
                                apiUrl = apiUrl,
                                name = LocaleText(
                                    lo = obj.stringOrNull("Name_LO") ?: "",
                                    en = obj.stringOrNull("Name_EN") ?: "",
                                ),
                                apiType = obj.stringOrNull("APIType") ?: "httpSimple",
                            )
                            log.add("  Source → $apiUrl (overwrites previous)")
                        }
                        "Update" -> {
                            updateServer = apiUrl
                            log.add("  Update → $apiUrl")
                        }
                        "UGC" -> {
                            ugcServer = apiUrl
                            log.add("  UGC → $apiUrl")
                        }
                        "Telemetry" -> {
                            telemetryServer = apiUrl
                            log.add("  Telemetry → $apiUrl")
                        }
                    }
                }
                // First successful mirror wins; stop trying other mirrors at same depth
                if (depth == 0) break
            } catch (e: Exception) {
                log.add("  Parse error: ${e.javaClass.simpleName}: ${e.message}")
                logger.error(TAG, "Parse error $sourcesUrl: ${e.message}")
                mirrorErrors.add(RuntimeException("Parse $sourcesUrl", e))
            }
        }

        // Build aggregated error when no source was found
        val aggregatedError: Throwable? = if (activeSource == null && mirrorErrors.isNotEmpty()) {
            val primary = RuntimeException(
                "Failed to fetch from index"
            )
            for (me in mirrorErrors) primary.addSuppressed(me)
            primary
        } else {
            null
        }

        return SourceDiscoveryResult(
            activeSource = activeSource,
            endpoints = ServiceEndpoints(homepage, ugcServer, updateServer, telemetryServer),
            protocolVersion = protocolVersion,
            diagnosticLog = log,
            error = aggregatedError,
            protocolTooNew = protocolTooNew,
        )
    }

    // ── Direct source (bypass index) ──────────────────────────────

    private suspend fun discoverDirect(
        httpClient: OkHttpClient,
        log: MutableList<String>,
    ): SourceDiscoveryResult {
        val serverUrl = (prefs.sourceServer.first()?.takeIf { it.isNotBlank() }
            ?: DEFAULT_SOURCE_SERVER).trim()

        log.add("Direct source: $serverUrl")

        var directError: Throwable? = null
        val source = if (serverUrl.lowercase().endsWith(".json")) {
            try {
                val body = fetchString(httpClient, serverUrl)
                val obj = json.parseToJsonElement(body).jsonObject
                ActiveSource(
                    apiUrl = obj.stringOrNull("APIURL") ?: serverUrl,
                    name = LocaleText(
                        lo = obj.stringOrNull("Name_LO") ?: "",
                        en = obj.stringOrNull("Name_EN") ?: "",
                    ),
                    apiType = obj.stringOrNull("APIType") ?: "httpSimple",
                )
            } catch (e: Exception) {
                log.add("  Failed to parse source JSON: ${e.message}")
                directError = RuntimeException("Failed to fetch from source: $serverUrl", e)
                null
            }
        } else {
            ActiveSource(apiUrl = serverUrl)
        }

        return SourceDiscoveryResult(
            activeSource = source,
            endpoints = ServiceEndpoints(),
            protocolVersion = null,
            diagnosticLog = log,
            error = if (source == null) directError else null,
        )
    }

    // ── Helpers ────────────────────────────────────────────────────

    private fun fetchString(httpClient: OkHttpClient, url: String): String {
        val request = Request.Builder().url(url).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw RuntimeException("HTTP ${response.code} for $url")
            }
            return response.body?.string() ?: throw RuntimeException("Empty body for $url")
        }
    }

    private fun isProtocolTooNew(remoteVersion: String): Boolean = try {
        Version(remoteVersion) > Version(CLIENT_PROTOCOL_VERSION)
    } catch (_: Exception) {
        false
    }

    private fun JsonObject.stringOrNull(key: String): String? =
        this[key]?.jsonPrimitive?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

    companion object {
        private const val TAG = "SourceDiscovery"
        const val CLIENT_PROTOCOL_VERSION = "2.0"
        private const val MAX_INDEX_DEPTH = 5

        const val DEFAULT_INDEX_SERVERS =
            "https://api.zbx1425.cn/bcs-index,http://api.zbx1425.cn/bcs-index"
        const val DEFAULT_SOURCE_SERVER = "https://api.bvecs.zbx1425.cn"
    }
}
