package me.zincbox.tscs.core.crypto

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Device-identity file encryption/decryption.
 *
 * - **V1 Legacy** (read-only in production): 3-line text format using
 *   AES/CBC/PKCS5Padding with PBKDF2-HMAC-SHA1, as written by old BCSC.
 * - **V2 Modern** (read-write): compact binary envelope using
 *   AES-256-GCM with PBKDF2-HMAC-SHA256, designed for the new external identity slots.
 */
object EnvelopeCrypto {

    private val UTF8 = StandardCharsets.UTF_8
    private val random = SecureRandom()

    // ── V1 Legacy (AES/CBC/PKCS5Padding) ───────────────────────────────

    private const val V1_ITERATION_COUNT = 1000
    private const val V1_KEY_LENGTH = 256
    private const val V1_SALT_LENGTH = 32
    private const val V1_DELIMITER = "]"
    private const val V1_KDF_ALGORITHM = "PBKDF2WithHmacSHA1"
    private const val V1_CIPHER_ALGORITHM = "AES/CBC/PKCS5Padding"

    /**
     * Decrypts a V1 legacy identity file.
     * @param content full text content of the 3-line file
     * @return the UUID payload, or null if decryption/verification fails
     */
    fun decryptV1(content: String): String? {
        return try {
            val lines = content.lines()
            if (lines.size < 3) return null
            val password = lines[2]
            val payload = v1Decrypt(lines[0], password) ?: return null
            val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(UTF8))
            if (base64Encode(digest) != lines[1]) return null
            payload
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Encrypts a payload in V1 legacy format (for testing round-trip compatibility).
     * @return 3-line text content ready to write to file
     */
    fun encryptV1(payload: String): String {
        val password = UUID.randomUUID().toString()
        val encrypted = v1Encrypt(payload, password)
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(UTF8))
        return "$encrypted\n${base64Encode(digest)}\n$password\n"
    }

    private fun v1Encrypt(plaintext: String, password: String): String {
        val salt = ByteArray(V1_SALT_LENGTH).also { random.nextBytes(it) }
        val key = v1DeriveKey(password, salt)
        val cipher = Cipher.getInstance(V1_CIPHER_ALGORITHM)
        val iv = ByteArray(cipher.blockSize).also { random.nextBytes(it) }
        cipher.init(Cipher.ENCRYPT_MODE, key, IvParameterSpec(iv))
        val cipherBytes = cipher.doFinal(plaintext.toByteArray(UTF8))
        return "${base64Encode(salt)}$V1_DELIMITER${base64Encode(iv)}$V1_DELIMITER${base64Encode(cipherBytes)}"
    }

    private fun v1Decrypt(ciphertext: String, password: String): String? {
        return try {
            val fields = ciphertext.split(V1_DELIMITER)
            if (fields.size != 3) return null
            val salt = base64Decode(fields[0])
            val iv = base64Decode(fields[1])
            val cipherBytes = base64Decode(fields[2])
            val key = v1DeriveKey(password, salt)
            val cipher = Cipher.getInstance(V1_CIPHER_ALGORITHM)
            cipher.init(Cipher.DECRYPT_MODE, key, IvParameterSpec(iv))
            String(cipher.doFinal(cipherBytes), UTF8)
        } catch (_: Exception) {
            null
        }
    }

    private fun v1DeriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, V1_ITERATION_COUNT, V1_KEY_LENGTH)
        val keyBytes = SecretKeyFactory.getInstance(V1_KDF_ALGORITHM).generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    // ── V2 Modern (AES-256-GCM) ────────────────────────────────────────

    private val V2_MAGIC = byteArrayOf(0x54, 0x53) // "TS"
    private const val V2_VERSION: Byte = 0x02
    private const val V2_SALT_LENGTH = 32
    private const val V2_NONCE_LENGTH = 12
    private const val V2_PASSWORD_LENGTH = 36 // UUID string length
    private const val V2_GCM_TAG_BITS = 128
    private const val V2_ITERATION_COUNT = 10_000
    private const val V2_KEY_LENGTH = 256
    private const val V2_KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val V2_CIPHER_ALGORITHM = "AES/GCM/NoPadding"

    /**
     * Binary layout:
     * ```
     * [0..1]       Magic "TS"
     * [2]          Version = 0x02
     * [3..34]      Salt (32 bytes)
     * [35..46]     Nonce (12 bytes)
     * [47..N-37]   Ciphertext + GCM tag (payload length + 16)
     * [N-36..N-1]  Password (36 bytes, random UUID string in UTF-8)
     * ```
     */
    fun encryptV2(payload: String): ByteArray {
        val password = UUID.randomUUID().toString()
        val salt = ByteArray(V2_SALT_LENGTH).also { random.nextBytes(it) }
        val nonce = ByteArray(V2_NONCE_LENGTH).also { random.nextBytes(it) }
        val key = v2DeriveKey(password, salt)

        val cipher = Cipher.getInstance(V2_CIPHER_ALGORITHM)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(V2_GCM_TAG_BITS, nonce))
        val ciphertextAndTag = cipher.doFinal(payload.toByteArray(UTF8))

        val out = ByteArrayOutputStream()
        out.write(V2_MAGIC)
        out.write(V2_VERSION.toInt())
        out.write(salt)
        out.write(nonce)
        out.write(ciphertextAndTag)
        out.write(password.toByteArray(UTF8))
        return out.toByteArray()
    }

    /**
     * Decrypts a V2 binary envelope.
     * @return the plaintext payload, or null if the data is corrupt or tampered
     */
    fun decryptV2(data: ByteArray): String? {
        return try {
            if (data.size < 2 + 1 + V2_SALT_LENGTH + V2_NONCE_LENGTH + 16 + V2_PASSWORD_LENGTH) return null
            if (data[0] != V2_MAGIC[0] || data[1] != V2_MAGIC[1]) return null
            if (data[2] != V2_VERSION) return null

            val passwordStart = data.size - V2_PASSWORD_LENGTH
            val password = String(data, passwordStart, V2_PASSWORD_LENGTH, UTF8)
            val salt = data.copyOfRange(3, 3 + V2_SALT_LENGTH)
            val nonce = data.copyOfRange(3 + V2_SALT_LENGTH, 3 + V2_SALT_LENGTH + V2_NONCE_LENGTH)
            val ciphertextAndTag = data.copyOfRange(3 + V2_SALT_LENGTH + V2_NONCE_LENGTH, passwordStart)

            val key = v2DeriveKey(password, salt)
            val cipher = Cipher.getInstance(V2_CIPHER_ALGORITHM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(V2_GCM_TAG_BITS, nonce))
            String(cipher.doFinal(ciphertextAndTag), UTF8)
        } catch (_: Exception) {
            null
        }
    }

    private fun v2DeriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, V2_ITERATION_COUNT, V2_KEY_LENGTH)
        val keyBytes = SecretKeyFactory.getInstance(V2_KDF_ALGORITHM).generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    // ── Shared utilities ───────────────────────────────────────────────

    private fun base64Encode(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(bytes)

    private fun base64Decode(str: String): ByteArray =
        Base64.getDecoder().decode(str)
}
