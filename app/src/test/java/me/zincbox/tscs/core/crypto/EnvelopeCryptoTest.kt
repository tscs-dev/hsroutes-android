package me.zincbox.tscs.core.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

class EnvelopeCryptoTest {

    // ── V1 Legacy ──────────────────────────────────────────────────

    @Test
    fun `V1 round-trip with UUID payload`() {
        val uuid = UUID.randomUUID().toString()
        val encrypted = EnvelopeCrypto.encryptV1(uuid)
        val decrypted = EnvelopeCrypto.decryptV1(encrypted)
        assertEquals(uuid, decrypted)
    }

    @Test
    fun `V1 round-trip with short payload`() {
        val payload = "hello"
        val encrypted = EnvelopeCrypto.encryptV1(payload)
        val decrypted = EnvelopeCrypto.decryptV1(encrypted)
        assertEquals(payload, decrypted)
    }

    @Test
    fun `V1 encrypted output has 3 lines`() {
        val encrypted = EnvelopeCrypto.encryptV1("test-payload")
        val lines = encrypted.trimEnd('\n').lines()
        assertEquals(3, lines.size)
    }

    @Test
    fun `V1 ciphertext line has two delimiters`() {
        val encrypted = EnvelopeCrypto.encryptV1("test")
        val ciphertextLine = encrypted.lines()[0]
        assertEquals(2, ciphertextLine.count { it == ']' })
    }

    @Test
    fun `V1 returns null for corrupted input`() {
        assertNull(EnvelopeCrypto.decryptV1("garbage"))
        assertNull(EnvelopeCrypto.decryptV1("line1\nline2"))
        assertNull(EnvelopeCrypto.decryptV1("a]b]c\nhash\nwrong-password"))
    }

    @Test
    fun `V1 returns null for tampered hash`() {
        val encrypted = EnvelopeCrypto.encryptV1("some-uuid")
        val lines = encrypted.lines().toMutableList()
        lines[1] = "AAAA" + lines[1].substring(4) // corrupt hash
        val tampered = lines.joinToString("\n")
        assertNull(EnvelopeCrypto.decryptV1(tampered))
    }

    @Test
    fun `V1 different encryptions produce different ciphertext`() {
        val payload = "same-payload"
        val enc1 = EnvelopeCrypto.encryptV1(payload)
        val enc2 = EnvelopeCrypto.encryptV1(payload)
        // Different random key + salt each time
        assertNotEquals(enc1, enc2)
        // But both decrypt to the same payload
        assertEquals(payload, EnvelopeCrypto.decryptV1(enc1))
        assertEquals(payload, EnvelopeCrypto.decryptV1(enc2))
    }
}
