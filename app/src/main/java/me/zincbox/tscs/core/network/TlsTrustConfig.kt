package me.zincbox.tscs.core.network

import android.content.Context
import androidx.annotation.Keep
import me.zincbox.tscs.R
import java.io.InputStream
import java.net.Socket
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

/**
 * TLS trust configuration for the two OkHttpClients:
 *
 * - **Catalog client**: 100% strict (system + bundled LE roots).
 * - **Download client**: strict for domain names; relaxed for pure-IP-literal
 *   hosts that appear after multi-hop 302 redirects from CDN dispatch.
 */
object TlsTrustConfig {

    // ── Public factory methods ─────────────────────────────────────────

    data class SslConfig(val socketFactory: SSLSocketFactory, val trustManager: X509TrustManager)

    fun createCatalogSslConfig(context: Context): SslConfig {
        val composite = CompositeX509TrustManager(context)
        val sslContext = javax.net.ssl.SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf(composite), null)
        return SslConfig(sslContext.socketFactory, composite)
    }

    fun createDownloadSslConfig(context: Context): SslConfig {
        val composite = CompositeX509TrustManager(context)
        val ipAware = IpAwareExtendedTrustManager(composite)
        val sslContext = javax.net.ssl.SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf(ipAware), null)
        return SslConfig(sslContext.socketFactory, ipAware)
    }

    // ── CompositeX509TrustManager ──────────────────────────────────────

    /**
     * Delegates to the system default [X509TrustManager]; on failure retries
     * with a custom store that includes bundled ISRG Root X1 & X2 certificates.
     */
    class CompositeX509TrustManager(context: Context) : X509TrustManager {

        private val systemTm: X509TrustManager = run {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(null as KeyStore?)
            tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
        }

        private val bundledTm: X509TrustManager = run {
            val cf = CertificateFactory.getInstance("X.509")
            val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
            for ((alias, resId) in listOf("isrg_x1" to R.raw.isrg_root_x1, "isrg_x2" to R.raw.isrg_root_x2)) {
                val stream: InputStream = context.resources.openRawResource(resId)
                stream.use { ks.setCertificateEntry(alias, cf.generateCertificate(it)) }
            }
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(ks)
            tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
        }

        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
            systemTm.checkClientTrusted(chain, authType)
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
            try {
                systemTm.checkServerTrusted(chain, authType)
            } catch (_: Exception) {
                bundledTm.checkServerTrusted(chain, authType)
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> =
            systemTm.acceptedIssuers + bundledTm.acceptedIssuers
    }

    // ── IpAwareExtendedTrustManager (for @DownloadHttpClient) ──────────

    /**
     * Extends strict TLS validation with a single exception: when the remote
     * host is a **pure IP literal** (detected without DNS), certificate errors
     * are suppressed. This covers the `domain → 302 domain → 302 IP:port`
     * download chain used by some CDN dispatch systems.
     */
    class IpAwareExtendedTrustManager(
        private val delegate: CompositeX509TrustManager,
    ) : X509ExtendedTrustManager() {

        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String, socket: Socket?) {
            delegate.checkClientTrusted(chain, authType)
        }

        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String, engine: SSLEngine?) {
            delegate.checkClientTrusted(chain, authType)
        }

        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
            delegate.checkClientTrusted(chain, authType)
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String, socket: Socket?) {
            val host = (socket?.inetAddress?.hostAddress) ?: ""
            checkServerTrustedInternal(chain, authType, host)
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String, engine: SSLEngine?) {
            val host = engine?.peerHost ?: ""
            checkServerTrustedInternal(chain, authType, host)
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
            delegate.checkServerTrusted(chain, authType)
        }

        /**
         * Retained by R8 (via @Keep) so that OkHttp's reflective lookup of the
         * three-arg overload succeeds at runtime.
         */
        @Keep
        fun checkServerTrusted(
            chain: Array<out X509Certificate>,
            authType: String,
            host: String,
        ): List<X509Certificate> {
            checkServerTrustedInternal(chain, authType, host)
            return chain.toList()
        }

        private fun checkServerTrustedInternal(
            chain: Array<out X509Certificate>,
            authType: String,
            host: String,
        ) {
            try {
                delegate.checkServerTrusted(chain, authType)
            } catch (e: Exception) {
                if (!IpLiteralUtils.isIpLiteral(host)) throw e
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = delegate.acceptedIssuers
    }

    // ── IpAwareHostnameVerifier (for @DownloadHttpClient) ──────────────

    /**
     * Falls back to accepting pure IP literals when standard hostname
     * verification fails.
     */
    class IpAwareHostnameVerifier : HostnameVerifier {
        override fun verify(hostname: String, session: SSLSession): Boolean {
            if (okhttp3.internal.tls.OkHostnameVerifier.verify(hostname, session)) return true
            return IpLiteralUtils.isIpLiteral(hostname)
        }
    }
}
