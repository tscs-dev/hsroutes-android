package me.zincbox.tscs.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {

    @Test
    fun `equal versions`() {
        assertEquals(Version("1.0"), Version("1.0"))
        assertEquals(Version("2.3.1"), Version("2.3.1"))
    }

    @Test
    fun `trailing zeros are equal`() {
        assertEquals(Version("1.0"), Version("1.0.0"))
        assertEquals(Version("1.0.0"), Version("1.0.0.0"))
        assertEquals(Version("2"), Version("2.0.0"))
    }

    @Test
    fun `greater and less comparisons`() {
        assertTrue(Version("2.0") > Version("1.0"))
        assertTrue(Version("1.1") > Version("1.0"))
        assertTrue(Version("1.0.1") > Version("1.0"))
        assertTrue(Version("1.0") < Version("1.1"))
        assertTrue(Version("1.9") < Version("1.10"))
    }

    @Test
    fun `multi-segment comparison`() {
        assertTrue(Version("1.2.3") < Version("1.2.4"))
        assertTrue(Version("1.2.3") < Version("1.3.0"))
        assertTrue(Version("1.2.3") < Version("2.0.0"))
    }

    @Test
    fun `suffix is stripped for comparison`() {
        assertEquals(Version("1.2.0-beta"), Version("1.2.0"))
        assertTrue(Version("1.2.1-rc1") > Version("1.2.0"))
        assertEquals("1.2.0", Version("1.2.0-beta").get())
    }

    @Test
    fun `get returns numeric part`() {
        assertEquals("1.2.3", Version("1.2.3").get())
        assertEquals("1.2.3", Version("1.2.3-alpha").get())
    }

    @Test
    fun `toString returns raw input`() {
        assertEquals("1.2.3-beta", Version("1.2.3-beta").toString())
        assertEquals("1.0", Version("1.0").toString())
    }

    @Test
    fun `hashCode consistent with equals`() {
        assertEquals(Version("1.0").hashCode(), Version("1.0.0").hashCode())
        assertEquals(Version("2.3").hashCode(), Version("2.3.0.0").hashCode())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `blank input throws`() {
        Version("")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non-numeric input throws`() {
        Version("abc")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `only suffix throws`() {
        Version("-beta")
    }

    @Test
    fun `single segment`() {
        assertEquals(Version("5"), Version("5.0"))
        assertTrue(Version("10") > Version("9"))
    }
}
