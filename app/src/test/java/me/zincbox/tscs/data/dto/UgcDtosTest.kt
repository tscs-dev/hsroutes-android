package me.zincbox.tscs.data.dto

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class UgcDtosTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `popseq2 response deserialization`() {
        val raw = """
        [
            { "PKG": "line_a", "VIEW": 1234, "DOWNLOAD": 567 },
            { "PKG": "line_b", "VIEW": 89, "DOWNLOAD": 12 }
        ]
        """.trimIndent()

        val entries = json.decodeFromString<List<UgcPopEntry>>(raw)
        assertEquals(2, entries.size)
        assertEquals("line_a", entries[0].pkg)
        assertEquals(1234, entries[0].view)
        assertEquals(567, entries[0].download)
    }

    @Test
    fun `query result deserialization`() {
        val raw = """{ "VIEW": "1500", "DOWNLOAD": "300" }"""
        val result = json.decodeFromString<UgcQueryResult>(raw)
        assertEquals("1500", result.view)
        assertEquals("300", result.download)
    }
}
