package me.zincbox.tscs.core.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class MessageFormatterTest {

    private fun format(pattern: String, vararg args: Any?): MessageFormatter.Formatted =
        MessageFormatter.format(pattern, arrayOf(*args))

    @Test
    fun `substitutes placeholders in order`() {
        assertEquals("Hi Alice, you have 3 messages", format("Hi {}, you have {} messages", "Alice", 3).message)
    }

    @Test
    fun `leaves unmatched placeholders intact and ignores extra arguments`() {
        assertEquals("only and {}", format("{} and {}", "only").message)
        assertEquals("first", format("{}", "first", "second").message)
        assertEquals("no placeholders", format("no placeholders", "ignored").message)
    }

    @Test
    fun `renders null and arrays like slf4j`() {
        assertEquals("value is null", format("value is {}", null).message)
        assertEquals("ints [1, 2, 3]", format("ints {}", intArrayOf(1, 2, 3)).message)
        assertEquals("objects [a, null]", format("objects {}", arrayOf("a", null)).message)
        val cyclic = arrayOfNulls<Any>(1)
        cyclic[0] = cyclic
        assertEquals("cyclic [[...]]", format("cyclic {}", cyclic).message)
    }

    @Test
    fun `escapes braces with backslashes`() {
        assertEquals("Set {} is not equal to 1,2", format("""Set \{} is not equal to {}""", "1,2").message)
        assertEquals("""path C:\file.zip""", format("""path C:\\{}""", "file.zip").message)
    }

    @Test
    fun `extracts trailing throwable from arguments`() {
        val error = IllegalStateException("boom")
        val formatted = format("failed for {}", "pack", error)
        assertEquals("failed for pack", formatted.message)
        assertSame(error, formatted.throwable)
    }

    @Test
    fun `treats a lone throwable argument as throwable, leaving placeholder literal`() {
        val error = IllegalStateException("boom")
        val formatted = format("failed for {}", error)
        assertEquals("failed for {}", formatted.message)
        assertSame(error, formatted.throwable)
    }

    @Test
    fun `formats throwable passed before the last position as toString`() {
        val error = IllegalStateException("boom")
        val formatted = format("first={} second={}", error, "tail")
        assertEquals("first=java.lang.IllegalStateException: boom second=tail", formatted.message)
        assertNull(formatted.throwable)
    }

    @Test
    fun `replaces throwing toString with marker`() {
        val bad = object {
            override fun toString(): String = throw IllegalStateException("no toString")
        }
        assertEquals("value [FAILED toString()]", format("value {}", bad).message)
    }
}
