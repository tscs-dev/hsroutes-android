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

    @Test
    fun `response total uses 200 content length`() {
        assertEquals(1024L, acceptedResponseTotalBytes(200, 0, 1024, null))
        assertEquals(0L, acceptedResponseTotalBytes(200, 100, -1, "bytes 100-199/1000"))
    }

    @Test
    fun `response total prefers numeric Content-Range and falls back to remaining length`() {
        assertEquals(1000L, acceptedResponseTotalBytes(206, 100, 900, "bytes 100-999/1000"))
        assertEquals(550L, acceptedResponseTotalBytes(206, 100, 450, "bytes 100-549/*"))
        assertEquals(0L, acceptedResponseTotalBytes(206, 100, -1, "bytes 100-549/*"))
    }

    @Test
    fun `response total rejects unknown status and overflow`() {
        assertEquals(0L, acceptedResponseTotalBytes(416, 0, 100, null))
        assertEquals(0L, acceptedResponseTotalBytes(206, Long.MAX_VALUE, 1, "bytes 9223372036854775807-9223372036854775807/*"))
    }

    @Test
    fun `required disk space saturates instead of wrapping`() {
        assertEquals(0L, requiredDiskSpaceBytes(0, 0, 10))
        assertEquals(110L, requiredDiskSpaceBytes(100, 0, 10))
        assertEquals(60L, requiredDiskSpaceBytes(100, 50, 10))
        assertEquals(10L, requiredDiskSpaceBytes(100, 200, 10))
        assertEquals(Long.MAX_VALUE, requiredDiskSpaceBytes(Long.MAX_VALUE, 0, 10))
        assertEquals(Long.MAX_VALUE, requiredDiskSpaceBytes(100, 0, Long.MAX_VALUE))
    }
}
