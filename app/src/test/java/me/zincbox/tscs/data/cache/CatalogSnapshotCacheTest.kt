package me.zincbox.tscs.data.cache

import kotlinx.serialization.json.Json
import me.zincbox.tscs.data.dto.CatalogPlatformSummary
import me.zincbox.tscs.data.dto.CatalogPackageDto
import me.zincbox.tscs.data.dto.CatalogResponse
import me.zincbox.tscs.data.dto.UploaderDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Tests the JSON serialization round-trip used by [CatalogSnapshotCache].
 * The actual file I/O (atomic write) is tested via instrumented tests;
 * here we verify the data model survives encode/decode.
 */
class CatalogSnapshotCacheTest {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private val sampleResponse = CatalogResponse(
        protocolVersion = "2.0",
        uploaders = listOf(
            UploaderDto(email = "test@example.com", nameLo = "测试", nameEn = "Test", nameSa = "ceshi"),
        ),
        packages = listOf(
            CatalogPackageDto(
                identifier = "line_a",
                uploader = "test@example.com",
                nameLo = "线路A",
                nameEn = "Line A",
                nameSa = "xianluA",
                timestamp = 1730000000,
                latestFiles = mapOf(
                    "hmmsim" to CatalogPlatformSummary("1.2.0", "125 MB"),
                    "hmmsimlegacy" to CatalogPlatformSummary("2.0.0", "140 MB"),
                ),
            )
        ),
    )

    @Test
    fun `encode and decode round-trip preserves all fields`() {
        val encoded = json.encodeToString(CatalogResponse.serializer(), sampleResponse)
        val decoded = json.decodeFromString<CatalogResponse>(encoded)

        assertEquals(sampleResponse.protocolVersion, decoded.protocolVersion)
        assertEquals(sampleResponse.uploaders.size, decoded.uploaders.size)
        assertEquals(sampleResponse.uploaders[0].email, decoded.uploaders[0].email)
        assertEquals(sampleResponse.uploaders[0].nameSa, decoded.uploaders[0].nameSa)

        val pkg = decoded.packages[0]
        assertEquals("line_a", pkg.identifier)
        assertEquals("test@example.com", pkg.uploader)
        assertEquals("线路A", pkg.nameLo)
        assertEquals(1730000000L, pkg.timestamp)

        assertEquals(2, pkg.latestFiles.size)
        assertEquals("1.2.0", pkg.latestFiles["hmmsim"]!!.version)
        assertEquals("125 MB", pkg.latestFiles["hmmsim"]!!.size)
        assertEquals("2.0.0", pkg.latestFiles["hmmsimlegacy"]!!.version)
    }

    @Test
    fun `empty catalog round-trips correctly`() {
        val empty = CatalogResponse(protocolVersion = "2.0")
        val encoded = json.encodeToString(CatalogResponse.serializer(), empty)
        val decoded = json.decodeFromString<CatalogResponse>(encoded)

        assertEquals("2.0", decoded.protocolVersion)
        assertEquals(0, decoded.uploaders.size)
        assertEquals(0, decoded.packages.size)
    }

    @Test
    fun `decode tolerates unknown fields`() {
        val withExtra = """
        {
            "protocolVersion": "2.0",
            "uploaders": [],
            "packages": [],
            "futureField": "some value",
            "anotherFuture": 42
        }
        """.trimIndent()

        val decoded = json.decodeFromString<CatalogResponse>(withExtra)
        assertNotNull(decoded)
        assertEquals("2.0", decoded.protocolVersion)
    }
}
