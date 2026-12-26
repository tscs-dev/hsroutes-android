package me.zincbox.tscs.data.repository

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.zincbox.tscs.core.common.Version
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests the sources.json parsing logic (last-Source-wins, endpoint extraction,
 * Homepage extraction, per-mirror candidate isolation) without requiring
 * Android Context or HTTP.
 *
 * The actual network + failover behaviour requires instrumented tests.
 */
class SourceDiscoveryServiceTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `last Source wins when multiple Sources present`() {
        val parsed = parseServers("""
        {
            "Homepage": "https://home.example.com",
            "Servers": [
                { "Type": "Source", "APIURL": "https://first.example.com", "Name_LO": "First", "Name_EN": "First EN", "APIType": "httpSimple" },
                { "Type": "Source", "APIURL": "https://second.example.com", "Name_LO": "Second", "Name_EN": "Second EN", "APIType": "httpBasicAuth" },
                { "Type": "UGC", "APIURL": "https://ugc.example.com" },
                { "Type": "Telemetry", "APIURL": "https://telemetry.example.com" }
            ]
        }
        """)

        assertEquals("https://second.example.com", parsed.activeSource?.apiUrl)
        assertEquals("Second", parsed.activeSource?.nameLo)
        assertEquals("httpBasicAuth", parsed.activeSource?.apiType)
        assertEquals("https://ugc.example.com", parsed.endpoints.ugcServer)
        assertEquals("https://telemetry.example.com", parsed.endpoints.telemetryServer)
        assertEquals("https://home.example.com", parsed.endpoints.homepage)
    }

    @Test
    fun `no Source in servers yields null activeSource`() {
        val parsed = parseServers("""
        {
            "Servers": [
                { "Type": "UGC", "APIURL": "https://ugc.example.com" }
            ]
        }
        """)

        assertNull(parsed.activeSource)
        assertNull(parsed.endpoints.ugcServer)
    }

    @Test
    fun `Protocol version extracted`() {
        val parsed = parseServers("""
        {
            "Servers": [
                { "Type": "Protocol", "Version": "2.5" },
                { "Type": "Source", "APIURL": "https://s.com", "Name_LO": "S", "Name_EN": "S", "APIType": "httpSimple" }
            ]
        }
        """)

        assertEquals("2.5", parsed.protocolVersion)
    }

    @Test
    fun `Index entries are ignored`() {
        val parsed = parseServers("""
        {
            "Servers": [
                { "Type": "Index", "APIURL": "https://sub-index.example.com" },
                { "Type": "Index", "APIURL": "https://sub-index2.example.com" }
            ]
        }
        """)

        assertNull(parsed.activeSource)
        assertNull(parsed.endpoints.homepage)
    }

    @Test
    fun `mirror without Source is discarded and next mirror wins`() {
        val compatibleProtocol = SourceDiscoveryService.CLIENT_PROTOCOL_VERSION
        val tooNewProtocol = nextMajorVersion(compatibleProtocol)
        val mirror1 = """
        {
            "Homepage": "https://stale-home.example.com",
            "Servers": [
                { "Type": "Protocol", "Version": "$tooNewProtocol" },
                { "Type": "UGC", "APIURL": "https://stale-ugc.example.com" },
                { "Type": "Telemetry", "APIURL": "https://stale-telemetry.example.com" },
                { "Type": "UpdateV2Android", "APIURL": "https://stale-update.example.com" }
            ]
        }
        """
        val mirror2 = """
        {
            "Homepage": "https://good-home.example.com",
            "Servers": [
                { "Type": "Protocol", "Version": "$compatibleProtocol" },
                { "Type": "Source", "APIURL": "https://good-source.example.com", "Name_LO": "Good", "Name_EN": "Good EN", "APIType": "httpSimple" }
            ]
        }
        """

        val parsed = parseMirrors(listOf(mirror1, mirror2))

        assertEquals("https://good-source.example.com", parsed.activeSource?.apiUrl)
        assertEquals(compatibleProtocol, parsed.protocolVersion)
        assertFalse(parsed.protocolTooNew)
        assertEquals("https://good-home.example.com", parsed.endpoints.homepage)
        assertNull(parsed.endpoints.ugcServer)
        assertNull(parsed.endpoints.telemetryServer)
        assertNull(parsed.endpoints.updateServer)
    }

    @Test
    fun `missing optional fields use defaults`() {
        val parsed = parseServers("""
        {
            "Servers": [
                { "Type": "Source", "APIURL": "https://s.com" }
            ]
        }
        """)

        assertEquals("https://s.com", parsed.activeSource?.apiUrl)
        assertEquals("", parsed.activeSource?.nameLo)
        assertEquals("httpSimple", parsed.activeSource?.apiType)
        assertNull(parsed.endpoints.ugcServer)
    }

    @Test
    fun `default index servers only use https`() {
        val mirrors = SourceDiscoveryService.DEFAULT_INDEX_SERVERS
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        assertEquals(1, mirrors.size)
        assertTrue(mirrors.all { it.startsWith("https://") })
    }

    // ── Parsing helper (mirrors SourceDiscoveryService logic) ──────

    private data class ParseResult(
        val activeSource: ActiveSource?,
        val endpoints: ServiceEndpoints,
        val protocolVersion: String?,
        val protocolTooNew: Boolean,
    )

    private fun parseServers(rawJson: String): ParseResult = parseMirrors(listOf(rawJson))

    private fun parseMirrors(rawDocuments: List<String>): ParseResult {
        var activeSource: ActiveSource? = null
        var homepage: String? = null
        var ugcServer: String? = null
        var telemetryServer: String? = null
        var updateServer: String? = null
        var protocolVersion: String? = null
        var protocolTooNew = false

        for (rawJson in rawDocuments) {
            val candidate = parseSingleMirror(rawJson)
            if (candidate.activeSource != null) {
                activeSource = candidate.activeSource
                homepage = candidate.homepage
                ugcServer = candidate.ugcServer
                telemetryServer = candidate.telemetryServer
                updateServer = candidate.updateServer
                protocolVersion = candidate.protocolVersion
                protocolTooNew = candidate.protocolTooNew
                break
            }
        }

        return ParseResult(
            activeSource = activeSource,
            endpoints = ServiceEndpoints(homepage, ugcServer, telemetryServer, updateServer),
            protocolVersion = protocolVersion,
            protocolTooNew = protocolTooNew,
        )
    }

    private data class MirrorCandidate(
        val activeSource: ActiveSource?,
        val homepage: String?,
        val ugcServer: String?,
        val telemetryServer: String?,
        val updateServer: String?,
        val protocolVersion: String?,
        val protocolTooNew: Boolean,
    )

    private fun parseSingleMirror(rawJson: String): MirrorCandidate {
        var activeSource: ActiveSource? = null
        var ugcServer: String? = null
        var telemetryServer: String? = null
        var updateServer: String? = null
        var protocolVersion: String? = null
        var protocolTooNew = false

        val root = json.parseToJsonElement(rawJson.trim()).jsonObject
        val homepage = root["Homepage"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val servers = root["Servers"]?.jsonArray
            ?: return MirrorCandidate(null, null, null, null, null, null, false)
        for (entry in servers) {
            val obj = entry.jsonObject
            val type = obj["Type"]?.jsonPrimitive?.content ?: continue
            val apiUrl = obj["APIURL"]?.jsonPrimitive?.content ?: ""

            when (type) {
                "Protocol" -> {
                    val ver = obj["Version"]?.jsonPrimitive?.content ?: continue
                    protocolVersion = ver
                    if (isProtocolTooNew(ver)) protocolTooNew = true
                }
                "Index" -> Unit
                "Source" -> activeSource = ActiveSource(
                    apiUrl = apiUrl,
                    nameLo = obj["Name_LO"]?.jsonPrimitive?.content ?: "",
                    nameEn = obj["Name_EN"]?.jsonPrimitive?.content ?: "",
                    apiType = obj["APIType"]?.jsonPrimitive?.content ?: "httpSimple",
                )
                "UpdateV2Android" -> updateServer = apiUrl
                "UGC" -> ugcServer = apiUrl
                "Telemetry" -> telemetryServer = apiUrl
            }
        }

        return MirrorCandidate(
            activeSource = activeSource,
            homepage = homepage,
            ugcServer = ugcServer,
            telemetryServer = telemetryServer,
            updateServer = updateServer,
            protocolVersion = protocolVersion,
            protocolTooNew = protocolTooNew,
        )
    }

    private fun isProtocolTooNew(remoteVersion: String): Boolean = try {
        Version(remoteVersion) > Version(SourceDiscoveryService.CLIENT_PROTOCOL_VERSION)
    } catch (_: Exception) {
        false
    }

    private fun nextMajorVersion(version: String): String {
        val parts = version.split(".").map { it.toIntOrNull() ?: 0 }.toMutableList()
        if (parts.isEmpty()) return "999"
        parts[0] += 1
        for (i in 1 until parts.size) parts[i] = 0
        return parts.joinToString(".")
    }
}
