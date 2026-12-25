package me.zincbox.tscs.data.telemetry

import android.os.Build
import android.os.Environment
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.extractTextFromHtml
import me.zincbox.tscs.core.common.toUserFriendlyString
import me.zincbox.tscs.core.storage.ParsedLocalFile
import me.zincbox.tscs.domain.model.LocalInventory
import java.util.UUID

internal data class TelemetryBase(
    val sid: String,
    val uuid: String,
    val appVer: String,
    val appCode: Int,
)

internal data class OutboxEvent(
    val eid: String,
    val payloadJson: String,
)

enum class RemovalReason(val wire: String) {
    USER_UNINSTALL("user_uninstall"),
    USER_CLEANUP("user_cleanup"),
    UPGRADE_REPLACE("upgrade_replace"),
    OTHER("other"),
    ;

    companion object {
        fun forUserDeleted(file: ParsedLocalFile): RemovalReason =
            if (file is ParsedLocalFile.ManagedBcs && file.platform == GamePlatform.HMMSIM) {
                USER_UNINSTALL
            } else {
                USER_CLEANUP
            }
    }
}

enum class DownloadResultKind(val wire: String) {
    COMPLETE("complete"),
    ERROR("error"),
    ABORT("abort"),
    PAUSED("paused"),
    INTERRUPTED("interrupted"),
}

enum class DownloadErrorKind(val wire: String) {
    NETWORK("network"),
    TIMEOUT("timeout"),
    HTTP("http"),
    DISK("disk"),
    CORRUPT("corrupt"),
    DEPLOY("deploy"),
    UNKNOWN("unknown"),
}

data class DownloadFailure(
    val kind: DownloadErrorKind,
    val http: Int?,
    val detail: String?,
    val userMessage: String,
    val retryable: Boolean,
)

data class DownloadResultInfo(
    val pkg: String,
    val ver: String,
    val platform: String,
    val dlId: String,
    val attNo: Int,
    val result: DownloadResultKind,
    val netBytes: Long,
    val durMs: Long?,
    val failure: DownloadFailure? = null,
)

internal data class DeviceSnapshot(
    val sdkInt: Int,
    val model: String,
    val maker: String,
    val abis: String,
    val storageTotal: Long,
    val storageFree: Long,
) {
    companion object {
        fun read(): DeviceSnapshot {
            val storage = Environment.getExternalStorageDirectory()
            return DeviceSnapshot(
                sdkInt = Build.VERSION.SDK_INT,
                model = Build.MODEL,
                maker = Build.MANUFACTURER,
                abis = Build.SUPPORTED_ABIS.joinToString(", "),
                storageTotal = storage.totalSpace.coerceAtLeast(0L),
                storageFree = storage.freeSpace.coerceAtLeast(0L),
            )
        }
    }
}

internal object TelemetryPayloads {

    const val MAX_DETAIL_UTF8_BYTES = 16384
    private const val TRUNCATED_SUFFIX = "\n...[truncated]"

    fun appStarted(
        base: TelemetryBase,
        tsMs: Long = System.currentTimeMillis(),
        device: DeviceSnapshot = DeviceSnapshot.read(),
    ): OutboxEvent = event(base, "app_started", tsMs) {
        put("sdk_int", device.sdkInt)
        put("model", device.model)
        put("maker", device.maker)
        put("abis", device.abis)
        put("storage_total", device.storageTotal.coerceAtLeast(0L))
        put("storage_free", device.storageFree.coerceAtLeast(0L))
    }

    fun inventorySnapshot(
        base: TelemetryBase,
        inventory: LocalInventory,
        tsMs: Long = System.currentTimeMillis(),
    ): OutboxEvent {
        val items = inventory.allFiles
            .map { identityOf(it) }
            .sortedWith(identityComparator)
        return event(base, "inventory_snapshot", tsMs) {
            put("items", buildJsonArray {
                for (item in items) {
                    add(buildJsonObject { putIdentityFields(item) })
                }
            })
        }
    }

    fun downloadResult(base: TelemetryBase, info: DownloadResultInfo): OutboxEvent {
        val failure = if (info.result == DownloadResultKind.ERROR) {
            requireNotNull(info.failure) { "download_result error requires failure" }
        } else {
            null
        }
        return event(base, "download_result", System.currentTimeMillis()) {
            put("pkg", info.pkg)
            put("ver", info.ver)
            put("plat", info.platform)
            put("dl_id", info.dlId.lowercase())
            put("att_no", info.attNo)
            put("result", info.result.wire)
            put("net_bytes", info.netBytes.coerceAtLeast(0L))
            put("dur_ms", info.durMs?.let { JsonPrimitive(it.coerceAtLeast(0L)) } ?: JsonNull)
            put("err", failure?.kind?.let { JsonPrimitive(it.wire) } ?: JsonNull)
            put(
                "http",
                if (failure?.kind == DownloadErrorKind.HTTP && failure.http != null) {
                    JsonPrimitive(failure.http)
                } else {
                    JsonNull
                },
            )
            put(
                "detail",
                failure?.detail?.takeIf { it.isNotBlank() }?.let {
                    JsonPrimitive(truncateDetailUtf8(it))
                } ?: JsonNull,
            )
        }
    }

    fun packageRemoves(
        base: TelemetryBase,
        parsedFiles: List<ParsedLocalFile>,
        reason: RemovalReason,
        tsMs: Long = System.currentTimeMillis(),
    ): List<OutboxEvent> {
        if (parsedFiles.isEmpty()) return emptyList()
        val grouped = parsedFiles
            .groupingBy { identityOf(it) }
            .eachCount()
            .entries
            .sortedWith(compareBy(identityComparator) { it.key })
        return grouped.map { (identity, files) ->
            event(base, "package_remove", tsMs) {
                put("kind", identity.kind)
                put("plat", identity.plat)
                put("reason", reason.wire)
                put("files", files)
                putIdentitySpecificFields(identity)
            }
        }
    }

    fun truncateDetailUtf8(text: String): String {
        if (text.toByteArray(Charsets.UTF_8).size <= MAX_DETAIL_UTF8_BYTES) return text
        val suffixBytes = TRUNCATED_SUFFIX.toByteArray(Charsets.UTF_8).size
        val limit = MAX_DETAIL_UTF8_BYTES - suffixBytes
        val sb = StringBuilder()
        var bytes = 0
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            val charCount = Character.charCount(codePoint)
            val codePointBytes = when {
                codePoint <= 0x7F -> 1
                codePoint <= 0x7FF -> 2
                codePoint <= 0xFFFF -> 3
                else -> 4
            }
            if (bytes + codePointBytes > limit) break
            sb.appendCodePoint(codePoint)
            bytes += codePointBytes
            index += charCount
        }
        return sb.toString() + TRUNCATED_SUFFIX
    }

    fun extractPlainText(raw: String, contentType: String?): String {
        val isHtml = contentType?.contains("html", ignoreCase = true) == true ||
            raw.trimStart().startsWith("<")
        return if (isHtml) {
            extractTextFromHtml(raw, maxLength = 32768)
        } else {
            raw.trim()
        }
    }

    fun throwableDetail(t: Throwable): String =
        truncateDetailUtf8(t.toUserFriendlyString(maxDepth = 8))

    fun httpErrorDetail(
        code: Int,
        reasonPhrase: String,
        requestMethod: String,
        requestUrl: String,
        contentType: String?,
        contentLength: String?,
        server: String?,
        rawBody: String,
    ): String {
        val statusLine = if (reasonPhrase.isBlank()) "HTTP $code" else "HTTP $code $reasonPhrase"
        val plainText = extractPlainText(rawBody, contentType)
        val raw = buildString {
            append(statusLine).append('\n')
            append("Request: ").append(requestMethod).append(' ').append(requestUrl).append('\n')
            append("Content-Type: ").append(contentType?.takeIf { it.isNotBlank() } ?: "-").append('\n')
            append("Content-Length: ").append(contentLength?.takeIf { it.isNotBlank() } ?: "-").append('\n')
            append("Server: ").append(server?.takeIf { it.isNotBlank() } ?: "-").append('\n')
            append('\n')
            append(plainText)
        }
        return truncateDetailUtf8(raw)
    }

    private data class FileIdentity(
        val kind: String,
        val plat: String,
        val pkg: String,
        val ver: String,
        val parent: String,
        val trains: String,
        val name: String,
    )

    private val identityComparator: Comparator<FileIdentity> =
        compareBy<FileIdentity> { it.plat }
            .thenBy { it.kind }
            .thenBy { it.pkg }
            .thenBy { it.ver }
            .thenBy { it.parent }
            .thenBy { it.trains }
            .thenBy { it.name }

    private fun identityOf(file: ParsedLocalFile): FileIdentity = when (file) {
        is ParsedLocalFile.ManagedBcs -> FileIdentity(
            kind = "package",
            plat = file.platform.apiName,
            pkg = file.packId,
            ver = file.version.raw,
            parent = "",
            trains = "",
            name = "",
        )
        is ParsedLocalFile.SwitchedRoute -> FileIdentity(
            kind = "change_train",
            plat = file.platform.apiName,
            pkg = "",
            ver = "",
            parent = file.parentPackId,
            trains = file.trainSummary,
            name = "",
        )
        is ParsedLocalFile.UnmanagedExternal -> FileIdentity(
            kind = "unmanaged",
            plat = file.platform.apiName,
            pkg = "",
            ver = "",
            parent = "",
            trains = "",
            name = file.displayName,
        )
    }

    private fun JsonObjectBuilder.putIdentityFields(identity: FileIdentity) {
        put("kind", identity.kind)
        put("plat", identity.plat)
        putIdentitySpecificFields(identity)
    }

    private fun JsonObjectBuilder.putIdentitySpecificFields(identity: FileIdentity) {
        when (identity.kind) {
            "package" -> {
                put("pkg", identity.pkg)
                put("ver", identity.ver)
            }
            "change_train" -> {
                put("parent", identity.parent)
                put("trains", identity.trains)
            }
            "unmanaged" -> put("name", identity.name)
        }
    }

    private fun event(
        base: TelemetryBase,
        type: String,
        tsMs: Long,
        block: JsonObjectBuilder.() -> Unit,
    ): OutboxEvent {
        val eid = UUID.randomUUID().toString()
        val payload = buildJsonObject {
            put("schema", 2)
            put("eid", eid)
            put("type", type)
            put("ts_ms", tsMs)
            put("sid", base.sid)
            put("uuid", base.uuid.lowercase())
            put("app_ver", base.appVer)
            put("app_code", base.appCode)
            block()
        }.toString()
        return OutboxEvent(eid, payload)
    }
}
