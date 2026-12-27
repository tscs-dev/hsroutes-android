package me.zincbox.tscs.data.dto

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogDtosTest {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Test
    fun `catalog response with omitted default fields`() {
        val raw = """
        {
            "protocolVersion": "2.0",
            "uploaders": [
                { "email": "test@example.com", "nameLo": "测试" }
            ],
            "packages": [
                {
                    "identifier": "example_line",
                    "uploader": "test@example.com",
                    "nameLo": "示例线路",
                    "timestamp": 1730000000,
                    "latestFiles": {
                        "hmmsim": { "version": "1.2.0", "size": "125 MB" }
                    }
                }
            ]
        }
        """.trimIndent()

        val catalog = json.decodeFromString<CatalogResponse>(raw)
        assertEquals("2.0", catalog.protocolVersion)
        assertEquals(1, catalog.uploaders.size)
        assertEquals("test@example.com", catalog.uploaders[0].email)
        assertEquals("", catalog.uploaders[0].nameSa)
        assertEquals(1, catalog.packages.size)

        val pkg = catalog.packages[0]
        assertEquals("example_line", pkg.identifier)
        assertEquals("test@example.com", pkg.uploader)
        assertEquals("", pkg.nameEn)
        assertEquals("", pkg.originLo)
        assertEquals("", pkg.thumbnail)
        assertEquals(1730000000L, pkg.timestamp)
        assertFalse(pkg.disallowSwitchTrain)

        val hmm = pkg.latestFiles["hmmsim"]!!
        assertEquals("1.2.0", hmm.version)
        assertEquals("125 MB", hmm.size)
    }

    @Test
    fun `catalog response with empty packages`() {
        val raw = """{ "protocolVersion": "2.0" }"""
        val catalog = json.decodeFromString<CatalogResponse>(raw)
        assertTrue(catalog.packages.isEmpty())
        assertTrue(catalog.uploaders.isEmpty())
    }

    @Test
    fun `dual platform package in catalog`() {
        val raw = """
        {
            "protocolVersion": "2.0",
            "uploaders": [],
            "packages": [{
                "identifier": "dual",
                "uploader": "u@e.com",
                "latestFiles": {
                    "hmmsim": { "version": "1.0.0", "size": "50 MB" },
                    "hmmsimlegacy": { "version": "2.0.0", "size": "60 MB" }
                }
            }]
        }
        """.trimIndent()

        val pkg = json.decodeFromString<CatalogResponse>(raw).packages[0]
        assertEquals(2, pkg.latestFiles.size)
        assertEquals("1.0.0", pkg.latestFiles["hmmsim"]!!.version)
        assertEquals("2.0.0", pkg.latestFiles["hmmsimlegacy"]!!.version)
    }

    @Test
    fun `catalog carries the reserved train switch restriction flag`() {
        val raw = """
        {
            "protocolVersion": "2.2",
            "packages": [{
                "identifier": "restricted",
                "uploader": "u@e.com",
                "disallowSwitchTrain": true
            }]
        }
        """.trimIndent()

        val pkg = json.decodeFromString<CatalogResponse>(raw).packages.single()

        assertTrue(pkg.disallowSwitchTrain)
    }
}
