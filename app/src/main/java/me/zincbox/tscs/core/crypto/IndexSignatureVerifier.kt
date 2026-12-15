package me.zincbox.tscs.core.crypto

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import me.zincbox.tscs.R
import java.io.ByteArrayInputStream
import java.security.KeyFactory
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Verifies ECDSA P-256 signatures on index server entries.
 *
 * Signatures are raw 64-byte `(r || s)` values, base64-encoded.
 * The public key is loaded from `res/raw/index_signing_key.pem`.
 */
@Singleton
class IndexSignatureVerifier @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val publicKey: ECPublicKey? by lazy { loadPublicKey() }

    /**
     * Verify a single server entry's signature.
     * @param entry The [JsonObject] for one Servers[] element.
     * @param signatureBase64 Base64-encoded raw 64-byte ECDSA signature.
     */
    fun verifyEntry(entry: JsonObject, signatureBase64: String): Boolean {
        val key = publicKey ?: return false
        return try {
            val canonical = CanonicalJson.canonicalize(entry)
            val data = canonical.toByteArray(Charsets.UTF_8)
            val sigBytes = Base64.getDecoder().decode(signatureBase64)
            verifyRawSignature(key, data, sigBytes)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Verify the "All" signature covering the entire Servers array.
     * @param serversArray The full `Servers` [JsonArray].
     * @param signatureBase64 Base64-encoded raw 64-byte ECDSA signature.
     */
    fun verifyAll(serversArray: JsonArray, signatureBase64: String): Boolean {
        val key = publicKey ?: return false
        return try {
            val canonical = CanonicalJson.canonicalize(serversArray)
            val data = canonical.toByteArray(Charsets.UTF_8)
            val sigBytes = Base64.getDecoder().decode(signatureBase64)
            verifyRawSignature(key, data, sigBytes)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Verify raw `(r || s)` ECDSA-P256 signature by converting to DER for the JCA API.
     */
    private fun verifyRawSignature(key: ECPublicKey, data: ByteArray, rawSig: ByteArray): Boolean {
        if (rawSig.size != 64) return false
        val derSig = rawToDer(rawSig)
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initVerify(key)
        sig.update(data)
        return sig.verify(derSig)
    }

    private fun loadPublicKey(): ECPublicKey? {
        return try {
            val pem = context.resources.openRawResource(R.raw.index_signing_key)
                .bufferedReader().readText()
            val base64 = pem.lineSequence()
                .filter { !it.startsWith("-----") }
                .joinToString("")
            val decoded = Base64.getDecoder().decode(base64)
            val spec = X509EncodedKeySpec(decoded)
            KeyFactory.getInstance("EC").generatePublic(spec) as ECPublicKey
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        /**
         * Convert raw 64-byte (r || s) ECDSA signature to DER encoding.
         *
         * DER format: SEQUENCE { INTEGER r, INTEGER s }
         * Each integer is unsigned big-endian with a leading 0x00 if the
         * high bit is set (to avoid being interpreted as negative).
         */
        internal fun rawToDer(raw: ByteArray): ByteArray {
            require(raw.size == 64)
            val r = raw.copyOfRange(0, 32)
            val s = raw.copyOfRange(32, 64)

            val rDer = integerToDer(r)
            val sDer = integerToDer(s)

            val seqLen = rDer.size + sDer.size
            val out = ByteArrayInputStream(ByteArray(0)) // placeholder
            val buf = mutableListOf<Byte>()
            buf.add(0x30.toByte()) // SEQUENCE tag
            if (seqLen < 128) {
                buf.add(seqLen.toByte())
            } else {
                buf.add(0x81.toByte())
                buf.add(seqLen.toByte())
            }
            buf.addAll(rDer.toList())
            buf.addAll(sDer.toList())
            return buf.toByteArray()
        }

        private fun integerToDer(value: ByteArray): ByteArray {
            // Strip leading zeros but keep at least one byte
            var start = 0
            while (start < value.size - 1 && value[start] == 0.toByte()) start++
            val trimmed = value.copyOfRange(start, value.size)

            val needsPad = trimmed[0].toInt() and 0x80 != 0
            val len = trimmed.size + (if (needsPad) 1 else 0)

            val buf = mutableListOf<Byte>()
            buf.add(0x02.toByte()) // INTEGER tag
            buf.add(len.toByte())
            if (needsPad) buf.add(0x00.toByte())
            buf.addAll(trimmed.toList())
            return buf.toByteArray()
        }
    }
}
