package me.zincbox.tscs.core.network

import android.os.Build
import me.zincbox.tscs.BuildConfig
import me.zincbox.tscs.core.crypto.ChecksumSigner
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import okhttp3.Interceptor
import okhttp3.Response
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OkHttp **Application Interceptor** that injects all `X-BCS-*` headers,
 * `User-Agent`, and `Referer` into every request.
 *
 * Registered via [OkHttpClient.Builder.addInterceptor] so that headers
 * survive multi-hop 301/302/303/307/308 redirects.
 *
 * If the caller has already set a header (e.g. `X-BCS-CHECKSUM` for download,
 * or a custom `Referer`), the caller's value is preserved.
 */
@Singleton
class ClientMetadataInterceptor @Inject constructor(
    private val uaProvider: UserAgentProvider,
    private val identityManager: DeviceIdentityManager,
) : Interceptor {

    /**
     * Cached from [AppPreferencesDataSource.preferEnglish] at startup.
     * Updated by Settings page via [setCachedPreferEnglish].
     */
    @Volatile
    var cachedPreferEnglish: Boolean = false

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val uuid = identityManager.currentUuid.value

        val builder = original.newBuilder()

        if (original.header("User-Agent") == null) {
            builder.header("User-Agent", uaProvider.getFullUserAgent())
        }
        if (original.header("Referer") == null) {
            builder.header("Referer", DEFAULT_REFERER)
        }
        if (original.header("X-BCS-CHECKSUM") == null) {
            builder.header("X-BCS-CHECKSUM", ChecksumSigner.signApi(uuid))
        }

        builder
            .header("X-BCS-UUID", uuid)
            .header("X-BCS-VERSION", BuildConfig.VERSION_NAME)
            .header("X-BCS-VERSION-CODE", BuildConfig.VERSION_CODE.toString())
            .header("X-BCS-CLIENT", "me.zincbox.tscs")
            .header("X-BCS-SDK", Build.VERSION.SDK_INT.toString())
            .header("X-BCS-LANG", resolveLanguage())

        return chain.proceed(builder.build())
    }

    private fun resolveLanguage(): String =
        if (cachedPreferEnglish) "en" else Locale.getDefault().toLanguageTag()

    companion object {
        const val DEFAULT_REFERER = "https://anti-hotlink.zbx1425.cn"
    }
}
