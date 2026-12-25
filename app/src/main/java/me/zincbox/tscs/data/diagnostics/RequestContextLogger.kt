package me.zincbox.tscs.data.diagnostics

import android.os.Build
import android.os.Environment
import kotlinx.coroutines.flow.first
import me.zincbox.tscs.BuildConfig
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.network.ClientMetadataInterceptor
import me.zincbox.tscs.core.network.UserAgentProvider
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.data.repository.SourceDiscoveryService
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Logs the client-side context that determines what the backend sees
 * (identity, language, build/device, endpoints, DevSpec) so a server response
 * can be reproduced from logs alone. Only logs at startup and when the
 * snapshot changes.
 */
@Singleton
class RequestContextLogger @Inject constructor(
    private val identityManager: DeviceIdentityManager,
    private val prefs: AppPreferencesDataSource,
    private val catalogRepository: CatalogRepository,
    private val interceptor: ClientMetadataInterceptor,
    private val uaProvider: UserAgentProvider,
) {
    private val log = AppLog.logger<RequestContextLogger>()
    private val lock = Any()
    private var lastSnapshot: String? = null

    suspend fun logSnapshot(reason: String) {
        val snapshot = try {
            buildSnapshot()
        } catch (e: Exception) {
            log.warn("Cannot build request context snapshot ({})", reason, e)
            return
        }
        synchronized(lock) {
            if (snapshot == lastSnapshot) return
            lastSnapshot = snapshot
        }
        log.info("Request context ({}): {}", reason, snapshot)
    }

    private suspend fun buildSnapshot(): String {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val offset = zone.rules.getOffset(Instant.ofEpochMilli(now)).id
        val utcHour = DateTimeFormatter.ofPattern("yyyyMMddHH", Locale.US)
            .withZone(ZoneOffset.UTC)
            .format(Instant.ofEpochMilli(now))
        val localeTag = Locale.getDefault().toLanguageTag()
        val preferEnglish = prefs.preferEnglish.first()
        val useUgcSource = prefs.useUgcSource.first()
        val chooseSource = prefs.chooseSource.first()
        val indexServers = prefs.indexServers.first()?.takeIf { it.isNotBlank() }
            ?: SourceDiscoveryService.DEFAULT_INDEX_SERVERS
        val state = catalogRepository.state.value

        @Suppress("DEPRECATION")
        val extStorage = Environment.getExternalStorageDirectory()

        return listOf(
            "uuid=${identityManager.currentUuid.value}",
            "locale=$localeTag",
            "preferEnglish=$preferEnglish",
            "xBcsLang=${if (interceptor.cachedPreferEnglish) "en" else localeTag}",
            "timeZone=${zone.id} ($offset)",
            "utcHour=$utcHour",
            "epochMillis=$now",
            "version=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "sdk=${Build.VERSION.SDK_INT}",
            "device=${Build.MANUFACTURER}/${Build.MODEL}",
            "abis=${Build.SUPPORTED_ABIS.joinToString(",")}",
            "extStorage=total:${extStorage.totalSpace} free:${extStorage.freeSpace}",
            "userAgent=${uaProvider.getFullUserAgent()}",
            "indexServers=$indexServers",
            "source=${state.source?.let { "${it.apiUrl} [${it.apiType}, ${it.nameEn.ifBlank { it.nameLo }}]" } ?: "none"}",
            "homepage=${state.endpoints.homepage ?: "none"}",
            "ugc=${state.endpoints.ugcServer ?: "none"}",
            "telemetry=${state.endpoints.telemetryServer ?: "none"}",
            "update=${state.endpoints.updateServer ?: "none"}",
            "useUgcSource=$useUgcSource",
            "chooseSource=$chooseSource",
            "offlineSnapshot=${state.isOfflineSnapshot}",
            "devSpecThrottle=${state.devSpec.throttleValue}",
            "devSpecNotice=${state.devSpec.noticeRaw ?: ""}",
        ).joinToString(" | ")
    }
}
