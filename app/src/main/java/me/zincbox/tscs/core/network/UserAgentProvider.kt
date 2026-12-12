package me.zincbox.tscs.core.network

import android.content.Context
import android.os.Build
import android.webkit.WebSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds the full `User-Agent` string per PRD 5.1:
 *
 * ```
 * {baseWebUa} HmmsimRoutes/{versionName} (X-BCS-UUID={uuid}; X-BCS-CLIENT=me.zincbox.tscs/{versionCode}; Android/{sdkInt};)
 * ```
 *
 * The custom segment is **appended** to the system UA (old code prepended it).
 */
@Singleton
class UserAgentProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identityManager: DeviceIdentityManager,
) {
    private val baseWebUa: String by lazy {
        try {
            WebSettings.getDefaultUserAgent(context)
        } catch (_: Exception) {
            System.getProperty("http.agent") ?: "Mozilla/5.0"
        }
    }

    private val versionName: String by lazy {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
        } catch (_: Exception) {
            "0.0.0"
        }
    }

    private val versionCode: Long by lazy {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
            } else {
                context.packageManager.getPackageInfo(context.packageName, 0).versionCode.toLong()
            }
        } catch (_: Exception) {
            0L
        }
    }

    fun getFullUserAgent(): String {
        val uuid = identityManager.currentUuid.value
        return "$baseWebUa HmmsimRoutes/$versionName " +
            "(X-BCS-UUID=$uuid; X-BCS-CLIENT=me.zincbox.tscs/$versionCode; " +
            "Android/${Build.VERSION.SDK_INT};)"
    }

    /** Original system UA without BCS metadata — used for third-party OAuth popups. */
    fun getBaseWebUserAgent(): String = baseWebUa
}
