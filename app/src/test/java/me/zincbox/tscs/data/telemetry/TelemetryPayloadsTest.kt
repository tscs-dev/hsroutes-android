package me.zincbox.tscs.data.telemetry

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.storage.ParsedLocalFile
import me.zincbox.tscs.domain.model.LocalInventory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID

class TelemetryPayloadsTest {

    private val base = TelemetryBase(
        sid = "5c5c7d26-cf95-4c10-8f34-733bf3540101",
        uuid = "6C65F39D-E452-4F6F-99DF-2457ED88A1A1",
        appVer = "2.0.0",
        appCode = 1,
    )

    private fun parse(event: OutboxEvent): JsonObject =
        Json.parseToJsonElement(event.payloadJson).jsonObject

    private fun JsonObject.str(key: String): String =
        (this[key] as JsonPrimitive).content

    private fun JsonObject.long(key: String): Long =
        (this[key] as JsonPrimitive).content.toLong()

    private fun JsonObject.int(key: String): Int =
        (this[key] as JsonPrimitive).content.toInt()

    private fun assertEnvelope(event: OutboxEvent, expectedType: String) {
        val payload = parse(event)
        assertEquals(2, payload.int("schema"))
        assertEquals(expectedType, payload.str("type"))
        assertEquals(event.eid, payload.str("eid"))
        assertTrue(
            "eid must be lowercase UUIDv4",
            event.eid.matches(Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")),
        )
        assertEquals(UUID.fromString(event.eid).toString(), event.eid)
        assertTrue(payload.long("ts_ms") > 0L)
        assertEquals(base.sid, payload.str("sid"))
        assertEquals(base.uuid.lowercase(), payload.str("uuid"))
        assertEquals(base.appVer, payload.str("app_ver"))
        assertEquals(base.appCode, payload.int("app_code"))
    }

    @Test
    fun `all event types carry schema 2 envelope`() {
        val appStarted = TelemetryPayloads.appStarted(
            base,
            tsMs = 1_700_000_000_000L,
            device = DeviceSnapshot(35, "Pixel", "Google", "arm64-v8a", 1L, 1L),
        )
        val inventory = TelemetryPayloads.inventorySnapshot(base, LocalInventory.EMPTY, tsMs = 1_700_000_000_001L)
        val download = TelemetryPayloads.downloadResult(
            base,
            DownloadResultInfo(
                pkg = "pkg", ver = "1.0.0", platform = "hmmsim",
                dlId = "1c3906ab-171c-4a31-bdb7-e8ea75fdc101", attNo = 1,
                result = DownloadResultKind.INTERRUPTED, netBytes = 0L, durMs = null,
            ),
        )
        val removed = TelemetryPayloads.packageRemoves(
            base,
            listOf(managed("pkg", "1.0.0")),
            RemovalReason.USER_UNINSTALL,
            tsMs = 1_700_000_000_002L,
        ).single()

        assertEnvelope(appStarted, "app_started")
        assertEnvelope(inventory, "inventory_snapshot")
        assertEnvelope(download, "download_result")
        assertEnvelope(removed, "package_remove")
    }

    @Test
    fun `app_started fields and storage clamps`() {
        val payload = parse(
            TelemetryPayloads.appStarted(
                base,
                tsMs = 123L,
                device = DeviceSnapshot(35, "Example Phone", "Example Maker", "arm64-v8a, armeabi-v7a", 128_000_000_000L, 48_000_000_000L),
            )
        )
        assertEquals(35, payload.int("sdk_int"))
        assertEquals("Example Phone", payload.str("model"))
        assertEquals("Example Maker", payload.str("maker"))
        assertEquals("arm64-v8a, armeabi-v7a", payload.str("abis"))
        assertEquals(128_000_000_000L, payload.long("storage_total"))
        assertEquals(48_000_000_000L, payload.long("storage_free"))

        val clamped = parse(
            TelemetryPayloads.appStarted(
                base,
                tsMs = 123L,
                device = DeviceSnapshot(35, "Phone", "Maker", "arm64-v8a", -1L, -2L),
            )
        )
        assertEquals(0L, clamped.long("storage_total"))
        assertEquals(0L, clamped.long("storage_free"))
    }

    @Test
    fun `inventory snapshot sorts deterministically and keeps raw fields`() {
        val files = listOf(
            ParsedLocalFile.ManagedBcs(File("b.zip"), GamePlatform.HMMSIM, "line_a_v1", Version("01.2"), 0, 0),
            ParsedLocalFile.ManagedBcs(File("a.zip"), GamePlatform.HMMSIM, "line_a_v1", Version("1.2.0-beta"), 0, 0),
            ParsedLocalFile.SwitchedRoute(File("c.zip"), GamePlatform.HMMSIM, "route", "TrainB, TrainA", 0, 0),
            ParsedLocalFile.UnmanagedExternal(File("d.zip"), GamePlatform.HMMSIM_LEGACY, "my pack.zip", 0, 0),
            ParsedLocalFile.ManagedBcs(File("e.zip"), GamePlatform.HMMSIM_LEGACY, "legacy", Version("2.0.0"), 0, 0),
        )
        val inventory = LocalInventory.from(files)
        val payload = parse(TelemetryPayloads.inventorySnapshot(base, inventory, tsMs = 10L))
        val items = payload["items"] as JsonArray
        assertEquals(5, items.size)

        val sorted = items.map { it.jsonObject }
        assertEquals(
            listOf("change_train", "package", "package", "package", "unmanaged"),
            sorted.map { it.str("kind") },
        )
        assertEquals("route", sorted[0].str("parent"))
        assertEquals("TrainB, TrainA", sorted[0].str("trains"))
        assertEquals("line_a_v1", sorted[1].str("pkg"))
        assertEquals("01.2", sorted[1].str("ver"))
        assertEquals("line_a_v1", sorted[2].str("pkg"))
        assertEquals("1.2.0-beta", sorted[2].str("ver"))
        assertEquals("legacy", sorted[3].str("pkg"))
        assertEquals("my pack.zip", sorted[4].str("name"))
        assertEquals("hmmsimlegacy", sorted[4].str("plat"))
        assertFalse(sorted[0].containsKey("pkg"))
        assertFalse(sorted[1].containsKey("parent"))
    }

    @Test
    fun `empty inventory still outputs empty items array`() {
        val payload = parse(TelemetryPayloads.inventorySnapshot(base, LocalInventory.EMPTY, tsMs = 10L))
        val items = payload["items"] as JsonArray
        assertTrue(items.isEmpty())
    }

    @Test
    fun `download result complete and interrupted use json null error fields`() {
        val complete = parse(
            TelemetryPayloads.downloadResult(
                base,
                DownloadResultInfo(
                    pkg = "pkg", ver = "1.2.0", platform = "hmmsim",
                    dlId = "1C3906AB-171C-4A31-BDB7-E8EA75FDC101", attNo = 2,
                    result = DownloadResultKind.COMPLETE, netBytes = 123L, durMs = 500L,
                ),
            )
        )
        assertEquals("complete", complete.str("result"))
        assertEquals("1c3906ab-171c-4a31-bdb7-e8ea75fdc101", complete.str("dl_id"))
        assertEquals(2, complete.int("att_no"))
        assertEquals(123L, complete.long("net_bytes"))
        assertEquals(500L, complete.long("dur_ms"))
        assertEquals(JsonNull, complete["err"])
        assertEquals(JsonNull, complete["http"])
        assertEquals(JsonNull, complete["detail"])

        val interrupted = parse(
            TelemetryPayloads.downloadResult(
                base,
                DownloadResultInfo(
                    pkg = "pkg", ver = "1.2.0", platform = "hmmsim",
                    dlId = "1c3906ab-171c-4a31-bdb7-e8ea75fdc101", attNo = 1,
                    result = DownloadResultKind.INTERRUPTED, netBytes = -5L, durMs = null,
                ),
            )
        )
        assertEquals("interrupted", interrupted.str("result"))
        assertEquals(0L, interrupted.long("net_bytes"))
        assertEquals(JsonNull, interrupted["dur_ms"])
        assertEquals(JsonNull, interrupted["err"])
        assertEquals(JsonNull, interrupted["http"])
        assertEquals(JsonNull, interrupted["detail"])
    }

    @Test
    fun `download result error projects failure and enforces http only for http errors`() {
        val http = parse(
            TelemetryPayloads.downloadResult(
                base,
                DownloadResultInfo(
                    pkg = "pkg", ver = "1.2.0", platform = "hmmsim",
                    dlId = "1c3906ab-171c-4a31-bdb7-e8ea75fdc101", attNo = 2,
                    result = DownloadResultKind.ERROR, netBytes = 10L, durMs = 20L,
                    failure = DownloadFailure(
                        kind = DownloadErrorKind.HTTP,
                        http = 503,
                        detail = "HTTP 503 Service Unavailable",
                        userMessage = "Service Unavailable",
                        retryable = true,
                    ),
                ),
            )
        )
        assertEquals("error", http.str("result"))
        assertEquals("http", http.str("err"))
        assertEquals(503, http.int("http"))
        assertEquals("HTTP 503 Service Unavailable", http.str("detail"))

        val network = parse(
            TelemetryPayloads.downloadResult(
                base,
                DownloadResultInfo(
                    pkg = "pkg", ver = "1.2.0", platform = "hmmsim",
                    dlId = "1c3906ab-171c-4a31-bdb7-e8ea75fdc101", attNo = 3,
                    result = DownloadResultKind.ERROR, netBytes = 10L, durMs = 20L,
                    failure = DownloadFailure(
                        kind = DownloadErrorKind.NETWORK,
                        http = 500,
                        detail = "   ",
                        userMessage = "network down",
                        retryable = true,
                    ),
                ),
            )
        )
        assertEquals("network", network.str("err"))
        assertEquals(JsonNull, network["http"])
        assertEquals(JsonNull, network["detail"])
    }

    @Test
    fun `truncateDetailUtf8 respects byte boundary and suffix`() {
        val exact = "a".repeat(TelemetryPayloads.MAX_DETAIL_UTF8_BYTES)
        assertEquals(exact, TelemetryPayloads.truncateDetailUtf8(exact))

        val over = TelemetryPayloads.truncateDetailUtf8("a".repeat(TelemetryPayloads.MAX_DETAIL_UTF8_BYTES + 1))
        assertTrue(over.toByteArray(Charsets.UTF_8).size <= TelemetryPayloads.MAX_DETAIL_UTF8_BYTES)
        assertTrue(over.endsWith("\n...[truncated]"))

        val emoji = "😀".repeat(5000)
        val truncatedEmoji = TelemetryPayloads.truncateDetailUtf8(emoji)
        assertTrue(truncatedEmoji.toByteArray(Charsets.UTF_8).size <= TelemetryPayloads.MAX_DETAIL_UTF8_BYTES)
        assertTrue(truncatedEmoji.endsWith("\n...[truncated]"))
        assertFalse(truncatedEmoji.contains('\uFFFD'))
        var i = 0
        while (i < truncatedEmoji.length) {
            val cp = truncatedEmoji.codePointAt(i)
            assertFalse(Character.isSurrogate(truncatedEmoji[i]) && Character.charCount(cp) == 1)
            i += Character.charCount(cp)
        }
    }

    @Test
    fun `httpErrorDetail formats headers and strips html`() {
        val detail = TelemetryPayloads.httpErrorDetail(
            code = 503,
            reasonPhrase = "Service Unavailable",
            requestMethod = "POST",
            requestUrl = "https://telemetry.example.com/v2/",
            contentType = "text/html; charset=utf-8",
            contentLength = "1234",
            server = "nginx",
            rawBody = "<html><head><title>x</title><script>alert(1)</script></head><body><p>Gateway down</p></body></html>",
        )
        assertTrue(detail.startsWith("HTTP 503 Service Unavailable\n"))
        assertTrue(detail.contains("Request: POST https://telemetry.example.com/v2/\n"))
        assertTrue(detail.contains("Content-Type: text/html; charset=utf-8\n"))
        assertTrue(detail.contains("Content-Length: 1234\n"))
        assertTrue(detail.contains("Server: nginx\n\n"))
        assertTrue(detail.contains("Gateway down"))
        assertFalse(detail.contains("alert(1)"))
        assertFalse(detail.contains("<p>"))

        val plain = TelemetryPayloads.httpErrorDetail(
            code = 500,
            reasonPhrase = "",
            requestMethod = "GET",
            requestUrl = "https://example.com/",
            contentType = null,
            contentLength = null,
            server = null,
            rawBody = "  plain error  ",
        )
        assertTrue(plain.startsWith("HTTP 500\n"))
        assertTrue(plain.contains("Content-Type: -\n"))
        assertTrue(plain.contains("Content-Length: -\n"))
        assertTrue(plain.contains("Server: -\n\n"))
        assertTrue(plain.endsWith("plain error"))

        val empty = TelemetryPayloads.httpErrorDetail(
            code = 500,
            reasonPhrase = "",
            requestMethod = "GET",
            requestUrl = "https://example.com/",
            contentType = null,
            contentLength = null,
            server = null,
            rawBody = "",
        )
        assertTrue(empty.endsWith("\n\n"))
    }

    @Test
    fun `throwableDetail includes class names and cause chain`() {
        val detail = TelemetryPayloads.throwableDetail(
            IllegalStateException("outer", RuntimeException("inner"))
        )
        assertTrue(detail.contains("IllegalStateException: outer"))
        assertTrue(detail.contains("RuntimeException: inner"))
        assertFalse(detail.contains("\tat "))
    }

    @Test
    fun `package removes group identical files and sort by identity`() {
        val files = listOf(
            managed("pkg", "1.0.0", GamePlatform.HMMSIM),
            managed("pkg", "1.0.0", GamePlatform.HMMSIM),
            ParsedLocalFile.SwitchedRoute(File("s.zip"), GamePlatform.HMMSIM, "pkg", "TrainB, TrainA", 0, 0),
            ParsedLocalFile.UnmanagedExternal(File("u.zip"), GamePlatform.HMMSIM_LEGACY, "custom.zip", 0, 0),
        )
        val events = TelemetryPayloads.packageRemoves(base, files, RemovalReason.OTHER, tsMs = 555L)
        assertEquals(3, events.size)
        events.forEach { assertEnvelope(it, "package_remove") }

        val payloads = events.map { parse(it) }
        assertEquals(listOf("change_train", "package", "unmanaged"), payloads.map { it.str("kind") })
        assertEquals(1, payloads[0].int("files"))
        assertEquals("pkg", payloads[0].str("parent"))
        assertEquals("TrainB, TrainA", payloads[0].str("trains"))
        assertEquals(2, payloads[1].int("files"))
        assertEquals("pkg", payloads[1].str("pkg"))
        assertEquals("1.0.0", payloads[1].str("ver"))
        assertEquals("other", payloads[1].str("reason"))
        assertEquals("custom.zip", payloads[2].str("name"))
        assertEquals("hmmsimlegacy", payloads[2].str("plat"))
        payloads.forEach { assertEquals(555L, it.long("ts_ms")) }
        assertNull(payloads[2]["pkg"])
        assertEquals(3, events.map { it.eid }.toSet().size)
    }

    @Test
    fun `package removes returns empty for empty input`() {
        assertTrue(TelemetryPayloads.packageRemoves(base, emptyList(), RemovalReason.USER_CLEANUP).isEmpty())
    }

    @Test
    fun `removal reason for user deleted follows platform and kind`() {
        assertEquals(
            RemovalReason.USER_UNINSTALL,
            RemovalReason.forUserDeleted(managed("pkg", "1.0.0", GamePlatform.HMMSIM)),
        )
        assertEquals(
            RemovalReason.USER_CLEANUP,
            RemovalReason.forUserDeleted(managed("pkg", "1.0.0", GamePlatform.HMMSIM_LEGACY)),
        )
        assertEquals(
            RemovalReason.USER_CLEANUP,
            RemovalReason.forUserDeleted(
                ParsedLocalFile.SwitchedRoute(File("s.zip"), GamePlatform.HMMSIM, "pkg", "T", 0, 0)
            ),
        )
        assertEquals(
            RemovalReason.USER_CLEANUP,
            RemovalReason.forUserDeleted(
                ParsedLocalFile.UnmanagedExternal(File("u.zip"), GamePlatform.HMMSIM, "u.zip", 0, 0)
            ),
        )
    }

    private fun managed(
        packId: String,
        version: String,
        platform: GamePlatform = GamePlatform.HMMSIM,
    ) = ParsedLocalFile.ManagedBcs(
        file = File("$packId-$version.zip"),
        platform = platform,
        packId = packId,
        version = Version(version),
        sizeBytes = 0,
        lastModifiedMillis = 0,
    )
}
