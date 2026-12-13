package me.zincbox.tscs.core.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests the pure-syntax IP literal detection path (API 26-28 fallback).
 * On JVM, Build.VERSION.SDK_INT == 0 so [IpLiteralUtils.isIpLiteral]
 * naturally delegates to the syntax-based check.
 */
class IpLiteralUtilsTest {

    // ── IPv4 ───────────────────────────────────────────────────────

    @Test
    fun `valid IPv4 addresses`() {
        assertTrue(IpLiteralUtils.isIpLiteral("192.168.1.1"))
        assertTrue(IpLiteralUtils.isIpLiteral("0.0.0.0"))
        assertTrue(IpLiteralUtils.isIpLiteral("255.255.255.255"))
        assertTrue(IpLiteralUtils.isIpLiteral("10.0.0.1"))
        assertTrue(IpLiteralUtils.isIpLiteral("1.2.3.4"))
    }

    @Test
    fun `invalid IPv4 addresses`() {
        assertFalse(IpLiteralUtils.isIpLiteral("256.1.1.1"))
        assertFalse(IpLiteralUtils.isIpLiteral("1.2.3"))
        assertFalse(IpLiteralUtils.isIpLiteral("1.2.3.4.5"))
        assertFalse(IpLiteralUtils.isIpLiteral("1.2.3.abc"))
        assertFalse(IpLiteralUtils.isIpLiteral("1.2.3.-1"))
    }

    // ── IPv6 ───────────────────────────────────────────────────────

    @Test
    fun `valid IPv6 addresses`() {
        assertTrue(IpLiteralUtils.isIpLiteral("::1"))
        assertTrue(IpLiteralUtils.isIpLiteral("fe80::1"))
        assertTrue(IpLiteralUtils.isIpLiteral("2001:db8::1"))
        assertTrue(IpLiteralUtils.isIpLiteral("2001:0db8:85a3:0000:0000:8a2e:0370:7334"))
    }

    @Test
    fun `IPv6 with brackets`() {
        assertTrue(IpLiteralUtils.isIpLiteral("[::1]"))
        assertTrue(IpLiteralUtils.isIpLiteral("[2001:db8::1]"))
    }

    @Test
    fun `invalid IPv6 addresses`() {
        assertFalse(IpLiteralUtils.isIpLiteral("2001:db8::xyz"))
        assertFalse(IpLiteralUtils.isIpLiteral("not:an:ip"))
    }

    // ── Hostnames (should be false) ────────────────────────────────

    @Test
    fun `hostnames return false`() {
        assertFalse(IpLiteralUtils.isIpLiteral("example.com"))
        assertFalse(IpLiteralUtils.isIpLiteral("api.zbx1425.cn"))
        assertFalse(IpLiteralUtils.isIpLiteral("localhost"))
    }

    // ── Edge cases ─────────────────────────────────────────────────

    @Test
    fun `blank and empty return false`() {
        assertFalse(IpLiteralUtils.isIpLiteral(""))
        assertFalse(IpLiteralUtils.isIpLiteral("   "))
        assertFalse(IpLiteralUtils.isIpLiteral("[]"))
    }
}
