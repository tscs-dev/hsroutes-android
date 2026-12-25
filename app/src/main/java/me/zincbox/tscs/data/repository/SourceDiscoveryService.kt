package me.zincbox.tscs.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.zincbox.tscs.BuildConfig
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.crypto.IndexSignatureVerifier
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.data.dto.FloorInfo
import me.zincbox.tscs.data.dto.UpdateV2Info
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

// ── Result models ──────────────────────────────────────────────────

data class SourceDiscoveryResult(
    val activeSource: ActiveSource?,
    val endpoints: ServiceEndpoints,
    val protocolVersion: String?,
    /** Aggregated error when discovery fails (carries per-mirror suppressed exceptions). */
    val error: Throwable? = null,
    /** True when the remote protocol version exceeds client support. */
    val protocolTooNew: Boolean = false,
    /** Non-null when a signed UpdateV2Android entry applies to this client. */
    val updateV2: UpdateV2Info? = null,
)

data class ActiveSource(
    val apiUrl: String,
    val nameLo: String = "",
    val nameEn: String = "",
    val apiType: String = "httpSimple",
)

data class ServiceEndpoints(
    val homepage: String? = null,
    val ugcServer: String? = null,
    val telemetryServer: String? = null,
    val updateServer: String? = null,
)

// ── Signature policy per server type ───────────────────────────────

enum class SignaturePolicy { REQUIRED, NONE }

private val SIGNATURE_POLICIES: Map<String, SignaturePolicy> = mapOf(
    "UpdateV2Android" to SignaturePolicy.REQUIRED,
    "Protocol" to SignaturePolicy.NONE,
    "Source" to SignaturePolicy.NONE,
    "Index" to SignaturePolicy.NONE,
    "UGC" to SignaturePolicy.NONE,
    "Telemetry" to SignaturePolicy.NONE,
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
    private val signatureVerifier: IndexSignatureVerifier,
) {
    suspend fun discoverSource(httpClient: OkHttpClient): SourceDiscoveryResult =
        withContext(Dispatchers.IO) {
            val mirrors = (prefs.indexServers.first()?.takeIf { it.isNotBlank() }
                ?: DEFAULT_INDEX_SERVERS)
                .split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() }
            discoverViaIndex(httpClient, mirrors)
        }

    // ── Index-based discovery ──────────────────────────────────────

    private fun discoverViaIndex(
        httpClient: OkHttpClient,
        initialMirrors: List<String>,
    ): SourceDiscoveryResult {
        var activeSource: ActiveSource? = null
        var homepage: String? = null
        var ugcServer: String? = null
        var telemetryServer: String? = null
        var updateServer: String? = null
        var protocolVersion: String? = null
        var protocolTooNew = false
        var updateV2: UpdateV2Info? = null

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

            logger.info(TAG, "Fetching $sourcesUrl")

            val body = try {
                fetchString(httpClient, sourcesUrl)
            } catch (e: Exception) {
                logger.warn(TAG, "Failed $sourcesUrl: ${e.message}")
                mirrorErrors.add(RuntimeException(sourcesUrl, e))
                continue
            }

            try {
                val root = json.parseToJsonElement(body).jsonObject
                homepage = root.stringOrNull("Homepage") ?: homepage

                val servers = root["Servers"]?.jsonArray ?: continue
                val signatures = root["Signatures"]?.jsonObject

                // Check "All" signature once per index document
                val allSigned = signatures?.stringOrNull("All")?.let { allSig ->
                    signatureVerifier.verifyAll(servers, allSig).also { ok ->
                        logger.info(TAG, "  Signatures.All: ${if (ok) "VALID" else "INVALID"}")
                    }
                } ?: false

                // Per-type occurrence counters for signature key lookup (e.g. "UpdateV2Android.0")
                val typeCounters = mutableMapOf<String, Int>()

                for (entry in servers) {
                    val obj = entry.jsonObject
                    val type = obj.stringOrNull("Type") ?: continue
                    val apiUrl = obj.stringOrNull("APIURL") ?: ""

                    // Compute occurrence index for this type
                    val typeIndex = typeCounters.getOrDefault(type, 0)
                    typeCounters[type] = typeIndex + 1

                    // Signature verification
                    val policy = SIGNATURE_POLICIES[type] ?: SignaturePolicy.NONE
                    val isSigned = if (allSigned) {
                        true
                    } else {
                        val sigKey = "$type.$typeIndex"
                        val entrySig = signatures?.stringOrNull(sigKey)
                        entrySig != null && signatureVerifier.verifyEntry(obj, entrySig).also { ok ->
                            logger.info(TAG, "  Sig $sigKey: ${if (ok) "VALID" else "INVALID"}")
                        }
                    }

                    if (policy == SignaturePolicy.REQUIRED && !isSigned) {
                        logger.warn(TAG, "Skipping $type entry: signature required but not valid")
                        continue
                    }

                    when (type) {
                        "Protocol" -> {
                            val ver = obj.stringOrNull("Version") ?: continue
                            protocolVersion = ver
                            logger.debug(TAG, "  Protocol: $ver")
                            if (isProtocolTooNew(ver)) {
                                protocolTooNew = true
                                logger.error(TAG, "Protocol $ver exceeds client support ($CLIENT_PROTOCOL_VERSION)")
                            }
                        }
                        "Index" -> {
                            if (apiUrl.isNotBlank() && apiUrl !in visitedUrls && depth + 1 <= MAX_INDEX_DEPTH) {
                                queue.addLast(apiUrl to depth + 1)
                                logger.debug(TAG, "  Index → $apiUrl (depth ${depth + 1})")
                            }
                        }
                        "Source" -> {
                            activeSource = ActiveSource(
                                apiUrl = apiUrl,
                                nameLo = obj.stringOrNull("Name_LO") ?: "",
                                nameEn = obj.stringOrNull("Name_EN") ?: "",
                                apiType = obj.stringOrNull("APIType") ?: "httpSimple",
                            )
                            logger.debug(TAG, "  Source → $apiUrl (overwrites previous)")
                        }
                        "UpdateV2Android" -> {
                            updateServer = apiUrl
                            val parsed = parseUpdateV2(obj, httpClient)
                            if (parsed != null) updateV2 = parsed
                            logger.debug(TAG, "  UpdateV2Android → $apiUrl")
                        }
                        "UGC" -> {
                            ugcServer = apiUrl
                            logger.debug(TAG, "  UGC → $apiUrl")
                        }
                        "Telemetry" -> {
                            telemetryServer = apiUrl
                            logger.debug(TAG, "  Telemetry → $apiUrl")
                        }
                    }
                }
                // First successful mirror wins; stop trying other mirrors at same depth
                if (depth == 0) break
            } catch (e: Exception) {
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
            endpoints = ServiceEndpoints(
                homepage = homepage,
                ugcServer = ugcServer,
                telemetryServer = telemetryServer,
                updateServer = updateServer,
            ),
            protocolVersion = protocolVersion,
            error = aggregatedError,
            protocolTooNew = protocolTooNew,
            updateV2 = updateV2,
        )
    }

    // ── UpdateV2Android parsing ───────────────────────────────────

    private fun parseUpdateV2(
        obj: JsonObject,
        httpClient: OkHttpClient
    ): UpdateV2Info? {
        val remoteVersion = obj.stringOrNull("Version") ?: return null
        val homepage = obj.stringOrNull("Homepage") ?: return null
        // This might be better named as "Description".
        // But "APIURL" naming is for HSRoutes v1 compatibility as it expects each "Server"
        //   to have an "APIURL" field.
        val descriptionUrl = obj.stringOrNull("APIURL")

        // Check if update is needed
        val needsUpdate = try {
            Version(remoteVersion) > Version(BuildConfig.VERSION_NAME)
        } catch (_: Exception) {
            false
        }

        if (!needsUpdate) {
            logger.debug(TAG, "    Already up to date (current: ${BuildConfig.VERSION_NAME})")
            return null
        }

        // Find matching floor
        val floorsObj = obj["Floors"]?.jsonObject
        val matchedFloor = findMatchingFloor(floorsObj, BuildConfig.VERSION_NAME)

        if (matchedFloor == null && floorsObj != null) {
            logger.debug(TAG, "    Update available but no Floor matches current version")
        }
        matchedFloor?.let {
            logger.debug(TAG, "    Floor matched: nonDismissable=${it.nonDismissable}")
        }

        var descriptionMarkdown: String? = null
        if (descriptionUrl != null) {
            try {
                descriptionMarkdown = fetchChangelogChain(descriptionUrl = descriptionUrl,
                    currentAppVersion = BuildConfig.VERSION_NAME,
                    httpClient, logger)
                logger.debug(TAG, "    Changelog fetched (${descriptionMarkdown.length} chars)")
            } catch (e: Exception) {
                logger.warn(TAG, "UpdateV2 changelog fetch failed: ${e.message}")
            }
        }

        return UpdateV2Info(
            version = remoteVersion,
            homepage = homepage,
            descriptionUrl = descriptionUrl,
            descriptionMarkdown = descriptionMarkdown,
            matchedFloor = matchedFloor,
        )
    }

    /**
     * Find the Floor entry whose key is >= current app version, picking the
     * smallest such key (most precise match).
     *
     * Floors semantics: each key V means "for clients with version <= V, show this".
     * So we find all keys where `currentVersion <= key`, then pick the smallest key.
     */
    @Suppress("SameParameterValue")
    private fun findMatchingFloor(floorsObj: JsonObject?, currentVersionStr: String): FloorInfo? {
        if (floorsObj == null) return null
        val currentVersion = try {
            Version(currentVersionStr)
        } catch (_: Exception) {
            return null
        }

        var bestKey: Version? = null
        var bestFloor: FloorInfo? = null

        for ((keyStr, value) in floorsObj) {
            val keyVersion = try { Version(keyStr) } catch (_: Exception) { continue }
            if (currentVersion <= keyVersion) {
                if (bestKey == null || keyVersion < bestKey) {
                    val floorObj = value.jsonObject
                    bestKey = keyVersion
                    bestFloor = FloorInfo(
                        nonDismissable = floorObj["NonDismissable"]
                            ?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false,
                        message = floorObj.stringOrNull("Message") ?: "",
                    )
                }
            }
        }

        return bestFloor
    }

    // ── Helpers ────────────────────────────────────────────────────

    private fun fetchString(httpClient: OkHttpClient, url: String): String {
        val request = Request.Builder().url(url).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw RuntimeException("HTTP ${response.code} for $url")
            }
            return response.body.string()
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
        private const val TAG = "SrcIndex"
        const val CLIENT_PROTOCOL_VERSION = "2.2"
        private const val MAX_INDEX_DEPTH = 5

        const val DEFAULT_INDEX_SERVERS =
            "https://api.zbx1425.cn/bcs-index,http://api.zbx1425.cn/bcs-index"
    }
}
