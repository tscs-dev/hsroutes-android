package me.zincbox.tscs.data.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentRangeTest {

    @Test
    fun `parses valid Content-Range headers`() {
        assertEquals(ParsedContentRange(0, 99, 100), parseContentRange("bytes 0-99/100"))
        assertEquals(ParsedContentRange(100, 199, 1000), parseContentRange("bytes  100-199/1000"))
        assertEquals(ParsedContentRange(100, 199, 1000), parseContentRange("  bytes 100-199/1000"))
        assertEquals(ParsedContentRange(0, 0, 1), parseContentRange("BYTES 0-0/1"))
        assertEquals(ParsedContentRange(100, 199, null), parseContentRange("bytes 100-199/*"))
    }

    @Test
    fun `rejects invalid Content-Range headers`() {
        listOf(
            null,
            "",
            "bytes 0-99",
            "bytes */100",
            "bytes 100-199/100",
            "bytes 200-199/1000",
            "bytes -1-99/100",
            "items 0-99/100",
        ).forEach { header ->
            assertNull("Should reject '$header'", parseContentRange(header))
        }
    }

    @Test
    fun `strong ETag detection rejects weak and blank values`() {
        assertTrue(isStrongEtag("etag"))
        assertTrue(isStrongEtag(" \"etag\" "))
        assertFalse(isStrongEtag("W/\"etag\""))
        assertFalse(isStrongEtag(" "))
        assertFalse(isStrongEtag(null))
    }

    @Test
    fun `resume requires positive offset and strong ETag`() {
        assertFalse(canResumeFromPartial(0, "etag"))
        assertFalse(canResumeFromPartial(100, null))
        assertFalse(canResumeFromPartial(100, " "))
        assertFalse(canResumeFromPartial(100, "W/\"e\""))
        assertTrue(canResumeFromPartial(100, "etag"))
    }
}
