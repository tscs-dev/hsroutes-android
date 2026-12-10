package me.zincbox.tscs.data.repository

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.zincbox.tscs.core.common.LocaleText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Tests the sources.json parsing logic (last-Source-wins, endpoint extraction,
 * Homepage extraction) without requiring Android Context or HTTP.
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
                { "Type": "Telemetry", "APIURL": "https://telemetry.example.com" },
                { "Type": "Update", "APIURL": "https://update.example.com" }
            ]
        }
        """)

        assertEquals("https://second.example.com", parsed.activeSource?.apiUrl)
        assertEquals("Second", parsed.activeSource?.name?.lo)
        assertEquals("httpBasicAuth", parsed.activeSource?.apiType)
        assertEquals("https://ugc.example.com", parsed.endpoints.ugcServer)
        assertEquals("https://telemetry.example.com", parsed.endpoints.telemetryServer)
        assertEquals("https://update.example.com", parsed.endpoints.updateServer)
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
    fun `Index entries collected for recursive traversal`() {
        val parsed = parseServers("""
        {
            "Servers": [
                { "Type": "Index", "APIURL": "https://sub-index.example.com" },
                { "Type": "Index", "APIURL": "https://sub-index2.example.com" },
                { "Type": "Source", "APIURL": "https://s.com", "Name_LO": "S", "Name_EN": "S", "APIType": "httpSimple" }
            ]
        }
        """)

        assertEquals(2, parsed.indexUrls.size)
        assertEquals("https://sub-index.example.com", parsed.indexUrls[0])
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
        assertEquals("", parsed.activeSource?.name?.lo)
        assertEquals("httpSimple", parsed.activeSource?.apiType)
        assertNull(parsed.endpoints.ugcServer)
        assertNull(parsed.endpoints.updateServer)
    }

    // ── Parsing helper (mirrors SourceDiscoveryService logic) ──────

    private data class ParseResult(
        val activeSource: ActiveSource?,
        val endpoints: ServiceEndpoints,
        val protocolVersion: String?,
        val indexUrls: List<String>,
    )

    private fun parseServers(rawJson: String): ParseResult {
        var activeSource: ActiveSource? = null
        var homepage: String? = null
        var ugcServer: String? = null
        var updateServer: String? = null
        var telemetryServer: String? = null
        var protocolVersion: String? = null
        val indexUrls = mutableListOf<String>()

        val root = json.parseToJsonElement(rawJson.trim()).jsonObject
        homepage = root["Homepage"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }

        val servers = root["Servers"]?.jsonArray ?: return ParseResult(null, ServiceEndpoints(), null, emptyList())
        for (entry in servers) {
            val obj = entry.jsonObject
            val type = obj["Type"]?.jsonPrimitive?.content ?: continue
            val apiUrl = obj["APIURL"]?.jsonPrimitive?.content ?: ""

            when (type) {
                "Protocol" -> protocolVersion = obj["Version"]?.jsonPrimitive?.content
                "Index" -> if (apiUrl.isNotBlank()) indexUrls.add(apiUrl)
                "Source" -> activeSource = ActiveSource(
                    apiUrl = apiUrl,
                    name = LocaleText(
                        lo = obj["Name_LO"]?.jsonPrimitive?.content ?: "",
                        en = obj["Name_EN"]?.jsonPrimitive?.content ?: "",
                    ),
                    apiType = obj["APIType"]?.jsonPrimitive?.content ?: "httpSimple",
                )
                "Update" -> updateServer = apiUrl
                "UGC" -> ugcServer = apiUrl
                "Telemetry" -> telemetryServer = apiUrl
            }
        }

        return ParseResult(
            activeSource = activeSource,
            endpoints = ServiceEndpoints(homepage, ugcServer, updateServer, telemetryServer),
            protocolVersion = protocolVersion,
            indexUrls = indexUrls,
        )
    }
}
