package me.zincbox.tscs.core.crypto

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tests the raw-to-DER ECDSA signature conversion logic.
 * Actual signature verification requires Android context (for public key resource).
 */
class IndexSignatureVerifierTest {

    @Test
    fun `rawToDer produces valid DER for simple values`() {
        // A 64-byte raw signature: 32 bytes r + 32 bytes s
        val r = ByteArray(32) { 0x01 }
        val s = ByteArray(32) { 0x02 }
        val raw = r + s

        val der = IndexSignatureVerifier.rawToDer(raw)

        // DER structure: 0x30 <len> 0x02 <r_len> <r_bytes> 0x02 <s_len> <s_bytes>
        assertEquals(0x30.toByte(), der[0])
        // Should start with SEQUENCE tag
        assert(der.size in 68..72) // typical DER size for P-256

        // Find r INTEGER
        assertEquals(0x02.toByte(), der[2])
    }

    @Test
    fun `rawToDer handles high-bit r needing padding`() {
        val r = ByteArray(32).apply { this[0] = 0xFF.toByte(); this[1] = 0x01 }
        val s = ByteArray(32) { 0x01 }
        val raw = r + s

        val der = IndexSignatureVerifier.rawToDer(raw)

        // r should have a leading 0x00 pad since high bit is set
        assertEquals(0x02.toByte(), der[2])
        val rLen = der[3].toInt() and 0xFF
        assertEquals(33, rLen) // 32 bytes + 1 padding byte
        assertEquals(0x00.toByte(), der[4]) // padding byte
    }

    @Test
    fun `rawToDer strips leading zeros from r`() {
        val r = ByteArray(32).apply { this[31] = 0x42 } // 31 leading zeros + 0x42
        val s = ByteArray(32) { 0x01 }
        val raw = r + s

        val der = IndexSignatureVerifier.rawToDer(raw)

        assertEquals(0x02.toByte(), der[2])
        val rLen = der[3].toInt() and 0xFF
        assertEquals(1, rLen) // stripped to just 0x42
        assertEquals(0x42.toByte(), der[4])
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rawToDer rejects wrong size`() {
        IndexSignatureVerifier.rawToDer(ByteArray(63))
    }
}
