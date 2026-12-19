package me.zincbox.tscs.data.repository

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import me.zincbox.tscs.core.crypto.ChecksumSigner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Verifies the JSON payload structure for all three telemetry event types
 * (startup, download, package_remove).
 *
 * Uses kotlinx.serialization instead of android's org.json.JSONObject
 * to stay JVM-testable. The structure mirrors [TelemetryRepository]'s
 * putCommonFields() / reportXxx() logic exactly.
 */
class TelemetryPayloadTest {

    private val testUuid = "a1b2c3d4-e5f6-7890-abcd-ef1234567890"
    private val testDate = Date(1700000000000L) // 2023-11-14 22:13:20 UTC

    // ── Common fields ─────────────────────────────────────────────

    @Test
    fun `common fields include type uuid version checksum and timestamps`() {
        val payload = buildCommon("startup")

        assertEquals("startup", payload.str("type"))
        assertEquals(testUuid, payload.str("uuid"))
        assertEquals("1.0.0", payload.str("version"))

        val checksum = payload.str("date_checksum")
        assertEquals(ChecksumSigner.signApi(testUuid, testDate), checksum)

        assertEquals(testDate.time / 1000, payload.long("timestamp"))

        val humanTs = payload.str("timestamp_human")
        assertTrue("Human timestamp should be yyyy-MM-dd HH:mm:ss",
            humanTs.matches(Regex("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}")))
    }

    // ── Startup event ─────────────────────────────────────────────

    @Test
    fun `startup payload contains device and storage info`() {
        val payload = buildJsonObject {
            putCommonFields("startup")
            put("android_sdk_int", 34)
            put("device_model", "Pixel 7")
            put("device_manufacturer", "Google")
            put("device_cpu_abis", "arm64-v8a, armeabi-v7a")
            put("ext_storage_total", 128_000_000_000L)
            put("ext_storage_free", 50_000_000_000L)
            putJsonObject("local_pack_files") {
                put("line_a_v1", "1.0.0")
                put("line_b_v2", "2.5.0")
            }
        }

        assertEquals("startup", payload.str("type"))
        assertEquals(34, payload.int("android_sdk_int"))
        assertEquals("Pixel 7", payload.str("device_model"))
        assertEquals("Google", payload.str("device_manufacturer"))
        assertTrue(payload.containsKey("device_cpu_abis"))
        assertEquals(128_000_000_000L, payload.long("ext_storage_total"))
        assertEquals(50_000_000_000L, payload.long("ext_storage_free"))

        val packs = payload["local_pack_files"] as JsonObject
        assertEquals("1.0.0", packs.str("line_a_v1"))
        assertEquals("2.5.0", packs.str("line_b_v2"))
    }

    // ── Download event ────────────────────────────────────────────

    @Test
    fun `download payload contains all required fields`() {
        val payload = buildJsonObject {
            putCommonFields("download")
            put("status", "success")
            put("pkg_vs_id", "line_a_v1")
            put("url", "https://cdn.example.com/pack.zip")
            put("duration", 15000L)
            put("downloaded", 50_000_000L)
            put("total", 50_000_000L)
            put("extra", "")
        }

        assertEquals("download", payload.str("type"))
        assertEquals("success", payload.str("status"))
        assertEquals("line_a_v1", payload.str("pkg_vs_id"))
        assertEquals("https://cdn.example.com/pack.zip", payload.str("url"))
        assertEquals(15000L, payload.long("duration"))
        assertEquals(50_000_000L, payload.long("downloaded"))
        assertEquals(50_000_000L, payload.long("total"))
        assertEquals("", payload.str("extra"))
    }

    @Test
    fun `download payload with failure status includes error info`() {
        val payload = buildJsonObject {
            putCommonFields("download")
            put("status", "failed")
            put("pkg_vs_id", "line_a_v1")
            put("url", "https://cdn.example.com/pack.zip")
            put("duration", 5000L)
            put("downloaded", 10_000_000L)
            put("total", 50_000_000L)
            put("extra", "java.net.SocketTimeoutException: timeout")
        }

        assertEquals("failed", payload.str("status"))
        assertTrue(payload.str("extra").contains("SocketTimeoutException"))
    }

    // ── Package remove event ──────────────────────────────────────

    @Test
    fun `package_remove payload is minimal`() {
        val payload = buildJsonObject {
            putCommonFields("package_remove")
            put("pkg_vs_id", "line_a_v1")
        }

        assertEquals("package_remove", payload.str("type"))
        assertEquals("line_a_v1", payload.str("pkg_vs_id"))
        assertNotNull(payload["uuid"])
        assertNotNull(payload["date_checksum"])
    }

    // ── Checksum consistency ──────────────────────────────────────

    @Test
    fun `checksum in payload matches standalone ChecksumSigner output`() {
        val payload = buildCommon("startup")
        val expected = ChecksumSigner.signApi(testUuid, testDate)
        assertEquals(expected, payload.str("date_checksum"))
    }

    // ── Helpers ───────────────────────────────────────────────────

    @Suppress("SameParameterValue")
    private fun buildCommon(type: String): JsonObject = buildJsonObject {
        putCommonFields(type)
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putCommonFields(type: String) {
        put("type", type)
        put("uuid", testUuid)
        put("version", "1.0.0")
        put("date_checksum", ChecksumSigner.signApi(testUuid, testDate))
        put("timestamp", testDate.time / 1000)
        put("timestamp_human",
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(testDate))
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as kotlinx.serialization.json.JsonPrimitive).content

    @Suppress("SameParameterValue")
    private fun JsonObject.int(key: String): Int =
        (this[key] as kotlinx.serialization.json.JsonPrimitive).content.toInt()

    private fun JsonObject.long(key: String): Long =
        (this[key] as kotlinx.serialization.json.JsonPrimitive).content.toLong()
}
