package me.zincbox.tscs.data.telemetry

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import me.zincbox.tscs.core.database.TelemetryOutboxEntity
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

internal object TelemetryProtocol {
    const val MAX_EVENTS_PER_BATCH = 100
    const val MAX_BATCH_UTF8_BYTES = 8 * 1024 * 1024
    const val GZIP_THRESHOLD_BYTES = 1024
    const val OUTBOX_RETENTION_MS = 30L * 24 * 60 * 60 * 1000
    const val OUTBOX_MAX_EVENTS = 50_000
    const val RETRY_BASE_DELAY_MS = 5_000L
    const val RETRY_MAX_DELAY_MS = 5 * 60 * 1000L
    const val MAX_ERROR_LOG_BODY_CHARS = 1024
    const val MAX_ACK_RESPONSE_BYTES = 64 * 1024

    fun buildBatchJson(
        events: List<TelemetryOutboxEntity>,
        batchId: String,
        sentMs: Long,
    ): String = buildString {
        append("{\"schema\":2,\"batch\":")
        append(JsonPrimitive(batchId))
        append(",\"sent_ms\":")
        append(sentMs)
        append(",\"events\":[")
        events.forEachIndexed { index, event ->
            if (index > 0) append(',')
            append(event.payloadJson)
        }
        append("]}")
    }

    fun gzipIfNeeded(json: String): GzipResult {
        val bytes = json.toByteArray(Charsets.UTF_8)
        if (bytes.size < GZIP_THRESHOLD_BYTES) return GzipResult(bytes, gzipped = false)
        val output = ByteArrayOutputStream()
        GZIPOutputStream(output).use { it.write(bytes) }
        return GzipResult(output.toByteArray(), gzipped = true)
    }

    fun selectBatch(
        oldest: List<TelemetryOutboxEntity>,
        batchId: String,
        sentMs: Long,
    ): BatchSelection {
        val baseBytes = buildBatchJson(emptyList(), batchId, sentMs).toByteArray(Charsets.UTF_8).size
        var usedBytes = baseBytes
        val selected = ArrayList<TelemetryOutboxEntity>()
        for (event in oldest.take(MAX_EVENTS_PER_BATCH)) {
            val payloadBytes = event.payloadJson.toByteArray(Charsets.UTF_8).size
            val delta = if (selected.isEmpty()) payloadBytes else 1 + payloadBytes
            if (usedBytes + delta > MAX_BATCH_UTF8_BYTES) {
                if (selected.isEmpty()) {
                    return BatchSelection(emptyList(), event.eid, payloadBytes)
                }
                break
            }
            selected += event
            usedBytes += delta
        }
        return BatchSelection(selected)
    }

    fun parseAckResponse(body: String): AckResponse? {
        val root = try {
            Json.parseToJsonElement(body)
        } catch (_: Exception) {
            return null
        }
        val obj = root as? JsonObject ?: return null
        val ackArray = obj["ack"] as? JsonArray ?: return null
        val ack = ArrayList<String>(ackArray.size)
        for (element in ackArray) {
            val primitive = element as? JsonPrimitive ?: return null
            if (!primitive.isString) return null
            ack += primitive.content
        }
        val rejectedArray = obj["rejected"] as? JsonArray ?: return null
        val rejected = ArrayList<RejectedEvent>(rejectedArray.size)
        for (element in rejectedArray) {
            val item = element as? JsonObject ?: return null
            val eidPrimitive = item["eid"] as? JsonPrimitive ?: return null
            if (!eidPrimitive.isString) return null
            val code = item["code"]?.let { value ->
                val primitive = value as? JsonPrimitive ?: return null
                if (!primitive.isString) return null
                primitive.content
            } ?: ""
            val retry = item["retry"]?.let { value ->
                val primitive = value as? JsonPrimitive ?: return null
                if (primitive.isString) return null
                primitive.booleanOrNull ?: return null
            } ?: false
            rejected += RejectedEvent(eidPrimitive.content, code, retry)
        }
        return AckResponse(ack, rejected)
    }

    fun backoffDelay(failureCount: Int, retryAfterMs: Long? = null): Long {
        if (retryAfterMs != null) {
            return retryAfterMs.coerceIn(1_000L, RETRY_MAX_DELAY_MS)
        }
        val shift = (failureCount - 1).coerceIn(0, 6)
        return (RETRY_BASE_DELAY_MS shl shift).coerceAtMost(RETRY_MAX_DELAY_MS)
    }

    fun parseRetryAfterMs(headerValue: String?): Long? {
        val seconds = headerValue?.trim()?.toLongOrNull() ?: return null
        val cappedSeconds = seconds.coerceIn(1L, RETRY_MAX_DELAY_MS / 1000L)
        return cappedSeconds * 1000L
    }

    fun isRetryableHttpStatus(code: Int): Boolean =
        code == 401 || code == 403 || code == 404 || code == 408 || code == 413 ||
            code == 425 || code == 429 || code in 500..599
}

internal data class GzipResult(
    val bytes: ByteArray,
    val gzipped: Boolean,
)

internal data class AckResponse(
    val ack: List<String>,
    val rejected: List<RejectedEvent>,
)

internal data class RejectedEvent(
    val eid: String,
    val code: String,
    val retry: Boolean,
)

internal data class BatchSelection(
    val events: List<TelemetryOutboxEntity>,
    val oversizedEid: String? = null,
    val oversizedBytes: Int = 0,
)
