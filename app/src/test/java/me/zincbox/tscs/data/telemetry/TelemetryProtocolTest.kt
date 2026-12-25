package me.zincbox.tscs.data.telemetry

import me.zincbox.tscs.core.database.TelemetryOutboxEntity
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

class TelemetryProtocolTest {

    private fun entity(id: Long, payload: String = """{"x":1}""") =
        TelemetryOutboxEntity(id = id, eid = "eid-$id", payloadJson = payload, queuedAtMs = id)

    @Test
    fun `buildBatchJson outputs exact envelope with raw payloads`() {
        val json = TelemetryProtocol.buildBatchJson(
            listOf(entity(1, """{"a":1}"""), entity(2, """{"b":2}""")),
            batchId = "batch-1",
            sentMs = 123L,
        )
        assertEquals(
            """{"schema":2,"batch":"batch-1","sent_ms":123,"events":[{"a":1},{"b":2}]}""",
            json,
        )
    }

    @Test
    fun `gzipIfNeeded compresses at exact 1024 byte threshold`() {
        val below = "a".repeat(1023)
        val belowResult = TelemetryProtocol.gzipIfNeeded(below)
        assertFalse(belowResult.gzipped)
        assertArrayEquals(below.toByteArray(Charsets.UTF_8), belowResult.bytes)

        val atThreshold = "a".repeat(1024)
        val atResult = TelemetryProtocol.gzipIfNeeded(atThreshold)
        assertTrue(atResult.gzipped)
        val decompressed = GZIPInputStream(ByteArrayInputStream(atResult.bytes)).use { it.readBytes() }
        assertArrayEquals(atThreshold.toByteArray(Charsets.UTF_8), decompressed)
    }

    @Test
    fun `selectBatch limits to 100 events`() {
        val events = (1L..105L).map { entity(it) }
        val selection = TelemetryProtocol.selectBatch(events, "batch", 1L)
        assertEquals(100, selection.events.size)
        assertEquals("eid-1", selection.events.first().eid)
        assertEquals("eid-100", selection.events.last().eid)
        assertNull(selection.oversizedEid)
    }

    @Test
    fun `selectBatch accepts event that exactly fills 8 MiB`() {
        val batchId = "batch"
        val sentMs = 1L
        val baseBytes = TelemetryProtocol.buildBatchJson(emptyList(), batchId, sentMs)
            .toByteArray(Charsets.UTF_8).size
        val payload = "a".repeat(TelemetryProtocol.MAX_BATCH_UTF8_BYTES - baseBytes)
        val selection = TelemetryProtocol.selectBatch(listOf(entity(1, payload)), batchId, sentMs)
        assertEquals(1, selection.events.size)
        assertNull(selection.oversizedEid)
        assertEquals(
            TelemetryProtocol.MAX_BATCH_UTF8_BYTES,
            TelemetryProtocol.buildBatchJson(selection.events, batchId, sentMs)
                .toByteArray(Charsets.UTF_8).size,
        )
    }

    @Test
    fun `selectBatch stops before overflowing and reports oversized single event`() {
        val batchId = "batch"
        val sentMs = 1L
        val baseBytes = TelemetryProtocol.buildBatchJson(emptyList(), batchId, sentMs)
            .toByteArray(Charsets.UTF_8).size
        val exactPayload = "a".repeat(TelemetryProtocol.MAX_BATCH_UTF8_BYTES - baseBytes)
        val twoEvents = TelemetryProtocol.selectBatch(
            listOf(entity(1, exactPayload), entity(2, """{"x":1}""")),
            batchId,
            sentMs,
        )
        assertEquals(1, twoEvents.events.size)
        assertEquals("eid-1", twoEvents.events.single().eid)

        val oversizedPayload = "a".repeat(TelemetryProtocol.MAX_BATCH_UTF8_BYTES)
        val oversized = TelemetryProtocol.selectBatch(listOf(entity(9, oversizedPayload)), batchId, sentMs)
        assertTrue(oversized.events.isEmpty())
        assertEquals("eid-9", oversized.oversizedEid)
        assertEquals(oversizedPayload.toByteArray(Charsets.UTF_8).size, oversized.oversizedBytes)
    }

    @Test
    fun `parseAckResponse parses valid response and defaults`() {
        val body = """
            {"ack":["e1","e2"],"rejected":[
              {"eid":"e3","code":"invalid_event","retry":false,"extra":1},
              {"eid":"e4"}
            ],"server_ms":1700000000000}
        """.trimIndent()
        val ack = TelemetryProtocol.parseAckResponse(body)
        assertNotNull(ack)
        assertEquals(listOf("e1", "e2"), ack!!.ack)
        assertEquals(2, ack.rejected.size)
        assertEquals(RejectedEvent("e3", "invalid_event", false), ack.rejected[0])
        assertEquals(RejectedEvent("e4", "", false), ack.rejected[1])
    }

    @Test
    fun `parseAckResponse rejects malformed responses`() {
        val invalidBodies = listOf(
            "{bad",
            "[]",
            """{"ack":"e1","rejected":[]}""",
            """{"ack":[1],"rejected":[]}""",
            """{"ack":[],"rejected":{}}""",
            """{"ack":[],"rejected":[{"eid":1}]}""",
            """{"ack":[],"rejected":[{"eid":"e1","code":1}]}""",
            """{"ack":[],"rejected":[{"eid":"e1","retry":"false"}]}""",
            """{"ack":[]}""",
        )
        invalidBodies.forEach { body ->
            assertNull("expected null for $body", TelemetryProtocol.parseAckResponse(body))
        }
    }

    @Test
    fun `backoff sequence doubles and caps at 5 minutes`() {
        val expected = listOf(5_000L, 10_000L, 20_000L, 40_000L, 80_000L, 160_000L, 300_000L, 300_000L)
        val actual = (1..8).map { TelemetryProtocol.backoffDelay(it) }
        assertEquals(expected, actual)
    }

    @Test
    fun `retry after parsing and backoff honor 5 minute cap`() {
        assertNull(TelemetryProtocol.parseRetryAfterMs(null))
        assertNull(TelemetryProtocol.parseRetryAfterMs("abc"))
        assertEquals(120_000L, TelemetryProtocol.parseRetryAfterMs("120"))
        assertEquals(300_000L, TelemetryProtocol.parseRetryAfterMs("9999"))
        assertEquals(300_000L, TelemetryProtocol.parseRetryAfterMs("999999999999999999"))
        assertEquals(1_000L, TelemetryProtocol.parseRetryAfterMs("0"))
        assertEquals(120_000L, TelemetryProtocol.backoffDelay(3, 120_000L))
        assertEquals(300_000L, TelemetryProtocol.backoffDelay(3, 999_999L))
    }

    @Test
    fun `http retry classification retries server config and transient statuses`() {
        val retryable = listOf(401, 403, 404, 408, 413, 425, 429, 500, 503, 599)
        retryable.forEach { code ->
            assertTrue("expected retryable: $code", TelemetryProtocol.isRetryableHttpStatus(code))
        }
        val dropped = listOf(200, 201, 301, 400, 405, 409, 422)
        dropped.forEach { code ->
            assertFalse("expected non-retryable: $code", TelemetryProtocol.isRetryableHttpStatus(code))
        }
    }
}
