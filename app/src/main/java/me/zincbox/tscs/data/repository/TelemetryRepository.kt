package me.zincbox.tscs.data.repository

import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import me.zincbox.tscs.BuildConfig
import me.zincbox.tscs.core.crypto.ChecksumSigner
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.di.ApplicationScope
import me.zincbox.tscs.di.CatalogHttpClient
import me.zincbox.tscs.domain.model.LocalInventory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fire-and-forget telemetry POST to `{TELEMETRY_SERVER}`.
 *
 * Three event types (per AUD-04): `startup`, `download`, `package_remove`.
 * All failures are silently ignored.
 */
@Singleton
class TelemetryRepository @Inject constructor(
    @CatalogHttpClient private val httpClient: OkHttpClient,
    private val catalogRepository: CatalogRepository,
    private val identityManager: DeviceIdentityManager,
    @ApplicationScope private val appScope: CoroutineScope,
) {
    private val log = AppLog.logger<TelemetryRepository>()

    fun reportStartup(localInventory: LocalInventory) {
        val payload = JSONObject().apply {
            putCommonFields("startup")
            put("android_sdk_int", Build.VERSION.SDK_INT)
            put("device_model", Build.MODEL)
            put("device_manufacturer", Build.MANUFACTURER)
            put("device_cpu_abis", Build.SUPPORTED_ABIS.joinToString(", "))
            put("ext_storage_total", android.os.Environment.getExternalStorageDirectory().totalSpace)
            put("ext_storage_free", android.os.Environment.getExternalStorageDirectory().freeSpace)
            put("local_pack_files", JSONObject().also { obj ->
                for (file in localInventory.allFiles) {
                    when (file) {
                        is me.zincbox.tscs.core.storage.ParsedLocalFile.ManagedBcs ->
                            obj.put(file.packId, file.version.toString())
                        is me.zincbox.tscs.core.storage.ParsedLocalFile.SwitchedRoute ->
                            obj.put("${file.parentPackId};${file.trainSummary}", "change_train")
                        is me.zincbox.tscs.core.storage.ParsedLocalFile.UnmanagedExternal ->
                            obj.put(file.displayName, "user")
                    }
                }
            })
        }
        sendAsync(payload)
    }

    fun reportDownload(
        status: String,
        pkgVsId: String,
        url: String,
        duration: Long,
        downloaded: Long,
        total: Long,
        extra: String = "",
    ) {
        val payload = JSONObject().apply {
            putCommonFields("download")
            put("status", status)
            put("pkg_vs_id", pkgVsId)
            put("url", url)
            put("duration", duration)
            put("downloaded", downloaded)
            put("total", total)
            put("extra", extra)
        }
        sendAsync(payload)
    }

    fun reportPackageRemove(pkgVsId: String) {
        val payload = JSONObject().apply {
            putCommonFields("package_remove")
            put("pkg_vs_id", pkgVsId)
        }
        sendAsync(payload)
    }

    // ── Internal ──────────────────────────────────────────────────

    private fun JSONObject.putCommonFields(type: String) {
        val uuid = identityManager.currentUuid.value
        val now = Date()
        put("type", type)
        put("uuid", uuid)
        put("version", BuildConfig.VERSION_NAME)
        put("date_checksum", ChecksumSigner.signApi(uuid, now))
        put("timestamp", now.time / 1000)
        put("timestamp_human", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(now))
    }

    private fun sendAsync(payload: JSONObject) {
        val type = payload.optString("type", "unknown")
        val telemetryUrl = catalogRepository.state.value.endpoints.telemetryServer
        if (telemetryUrl == null) {
            log.debug("Telemetry {} skipped: no telemetry server", type)
            return
        }
        appScope.launch(Dispatchers.IO) {
            try {
                val body = payload.toString().toRequestBody("application/json".toMediaType())
                val request = Request.Builder().url(telemetryUrl).post(body).build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        log.debug("Telemetry {} failed: HTTP {}", type, response.code)
                    }
                }
            } catch (e: Exception) {
                log.debug("Telemetry {} error", type, e)
            }
        }
    }
}
