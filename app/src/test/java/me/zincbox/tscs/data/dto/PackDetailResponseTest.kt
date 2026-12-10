package me.zincbox.tscs.data.dto

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackDetailResponseTest {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Test
    fun `flat file array with defaults`() {
        val raw = """
        {
            "identifier": "example_line",
            "files": [
                { "platform": "hmmsim", "version": "1.2.0", "size": "125 MB", "fileUrl": "https://cdn/a.zip" },
                { "platform": "hmmsim", "version": "1.1.0", "size": "118 MB", "fileUrl": "https://cdn/b.zip" },
                { "platform": "hmmsimlegacy", "version": "2.0.1", "size": "140 MB", "fileUrl": "https://cdn/c.zip" }
            ]
        }
        """.trimIndent()

        val detail = json.decodeFromString<PackDetailResponse>(raw)
        assertEquals("example_line", detail.identifier)
        assertEquals(3, detail.files.size)

        // Default flags
        assertTrue(detail.files[0].sourceChoose)
        assertFalse(detail.files[0].noFile)
        assertFalse(detail.files[0].guidedDownload)
        assertFalse(detail.files[0].forceView)
        assertEquals("", detail.files[0].referer)
    }

    @Test
    fun `package-level flags present`() {
        val raw = """
        {
            "identifier": "special",
            "homepage": "https://example.com",
            "autoOpen": true,
            "disallowSwitchTrain": true,
            "files": [
                { "platform": "hmmsim", "version": "1.0.0", "fileUrl": "https://cdn/x.zip", "sourceChoose": false }
            ]
        }
        """.trimIndent()

        val detail = json.decodeFromString<PackDetailResponse>(raw)
        assertTrue(detail.autoOpen)
        assertTrue(detail.disallowSwitchTrain)
        assertEquals("https://example.com", detail.homepage)
        assertFalse(detail.files[0].sourceChoose)
    }

    @Test
    fun `groupBy platform works correctly`() {
        val raw = """
        {
            "identifier": "grouped",
            "files": [
                { "platform": "hmmsim", "version": "2.0.0", "fileUrl": "" },
                { "platform": "hmmsim", "version": "1.0.0", "fileUrl": "" },
                { "platform": "hmmsimlegacy", "version": "1.0.0", "fileUrl": "" }
            ]
        }
        """.trimIndent()

        val detail = json.decodeFromString<PackDetailResponse>(raw)
        val grouped = detail.files.groupBy { it.platform }
        assertEquals(2, grouped["hmmsim"]!!.size)
        assertEquals(1, grouped["hmmsimlegacy"]!!.size)
    }
}
