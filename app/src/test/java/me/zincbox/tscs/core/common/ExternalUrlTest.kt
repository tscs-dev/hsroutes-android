package me.zincbox.tscs.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalUrlTest {

    @Test
    fun `blank input returns null`() {
        assertNull(normalizeExternalUrl(""))
        assertNull(normalizeExternalUrl("   "))
    }

    @Test
    fun `scheme-less host gets https prefix`() {
        assertEquals("https://example.com", normalizeExternalUrl("example.com"))
        assertEquals(
            "https://www.example.com:8080/a?b=1",
            normalizeExternalUrl("www.example.com:8080/a?b=1"),
        )
    }

    @Test
    fun `explicit schemes are preserved`() {
        assertEquals("https://example.com/x", normalizeExternalUrl("  https://example.com/x  "))
        assertEquals("http://example.com", normalizeExternalUrl("http://example.com"))
        assertEquals("HTTPS://EXAMPLE.COM", normalizeExternalUrl("HTTPS://EXAMPLE.COM"))
        assertEquals("weixin://dl/chat", normalizeExternalUrl("weixin://dl/chat"))
    }

    @Test
    fun `protocol-relative urls get https`() {
        assertEquals("https://example.com/path", normalizeExternalUrl("//example.com/path"))
        assertEquals("https://example.com", normalizeExternalUrl("  //example.com  "))
    }

    @Test
    fun `non-hierarchical schemes are preserved`() {
        assertEquals("mailto:a@b.com", normalizeExternalUrl("mailto:a@b.com"))
        assertEquals("tel:12345", normalizeExternalUrl("tel:12345"))
        assertEquals("SMS:12345", normalizeExternalUrl("SMS:12345"))
    }
}
