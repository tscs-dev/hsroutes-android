package me.zincbox.tscs.core.crypto

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class CanonicalJsonTest {

    private val json = Json

    @Test
    fun `object keys sorted alphabetically`() {
        val element = json.parseToJsonElement("""{"z":"last","a":"first","m":"mid"}""")
        assertEquals("""{"a":"first","m":"mid","z":"last"}""", CanonicalJson.canonicalize(element))
    }

    @Test
    fun `nested objects sorted recursively`() {
        val element = json.parseToJsonElement("""{"b":{"z":1,"a":2},"a":3}""")
        assertEquals("""{"a":3,"b":{"a":2,"z":1}}""", CanonicalJson.canonicalize(element))
    }

    @Test
    fun `array order preserved`() {
        val element = json.parseToJsonElement("""[3,1,2]""")
        assertEquals("[3,1,2]", CanonicalJson.canonicalize(element))
    }

    @Test
    fun `no whitespace in output`() {
        val element = json.parseToJsonElement("""  { "a" : 1 , "b" : [ 2 , 3 ] }  """)
        assertEquals("""{"a":1,"b":[2,3]}""", CanonicalJson.canonicalize(element))
    }

    @Test
    fun `string escaping`() {
        val element = json.parseToJsonElement("""{"msg":"hello\nworld\"end"}""")
        assertEquals("""{"msg":"hello\nworld\"end"}""", CanonicalJson.canonicalize(element))
    }

    @Test
    fun `control characters escaped as unicode`() {
        val element = json.parseToJsonElement("""{"x":"\u0001"}""")
        assertEquals("""{"x":"\u0001"}""", CanonicalJson.canonicalize(element))
    }

    @Test
    fun `boolean and null preserved`() {
        val element = json.parseToJsonElement("""{"a":true,"b":false,"c":null}""")
        assertEquals("""{"a":true,"b":false,"c":null}""", CanonicalJson.canonicalize(element))
    }

    @Test
    fun `number normalization - trailing zeros removed`() {
        assertEquals("1", CanonicalJson.normalizeNumber("1.0"))
        assertEquals("1", CanonicalJson.normalizeNumber("1.00"))
        assertEquals("1.1", CanonicalJson.normalizeNumber("1.10"))
    }

    @Test
    fun `number normalization - integer preserved`() {
        assertEquals("100", CanonicalJson.normalizeNumber("100"))
        assertEquals("42", CanonicalJson.normalizeNumber("42"))
    }

    @Test
    fun `number normalization - negative zero`() {
        assertEquals("0", CanonicalJson.normalizeNumber("-0"))
        assertEquals("0", CanonicalJson.normalizeNumber("-0.0"))
    }

    @Test
    fun `number normalization - zero variants`() {
        assertEquals("0", CanonicalJson.normalizeNumber("0"))
        assertEquals("0", CanonicalJson.normalizeNumber("0.0"))
        assertEquals("0", CanonicalJson.normalizeNumber("0.00"))
    }

    @Test
    fun `number normalization - decimal`() {
        assertEquals("3.14", CanonicalJson.normalizeNumber("3.14"))
        assertEquals("0.5", CanonicalJson.normalizeNumber("0.50"))
    }

    @Test
    fun `realistic UpdateV2Android entry`() {
        val element = json.parseToJsonElement("""{
            "Type": "UpdateV2Android",
            "Version": "2.1.0",
            "Homepage": "https://example.com/install",
            "Description": "https://example.com/2.1.0.md",
            "Floors": {
                "2.0.0": {
                    "NonDismissable": true,
                    "Message": "Please update."
                },
                "2.0.4": {
                    "Message": "Missing features."
                }
            }
        }""")
        val canonical = CanonicalJson.canonicalize(element)
        // Verify keys are sorted
        assert(canonical.indexOf("\"Description\"") < canonical.indexOf("\"Floors\""))
        assert(canonical.indexOf("\"Floors\"") < canonical.indexOf("\"Homepage\""))
        assert(canonical.indexOf("\"Homepage\"") < canonical.indexOf("\"Type\""))
        // Verify no whitespace outside strings
        assert(!canonical.contains(" :"))
        assert(!canonical.contains(": "))
    }
}
