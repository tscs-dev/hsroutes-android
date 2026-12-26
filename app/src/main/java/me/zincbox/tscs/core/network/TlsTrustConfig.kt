package me.zincbox.tscs.core.network

import android.annotation.SuppressLint
import android.content.Context
import me.zincbox.tscs.R
import java.io.InputStream
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * TLS trust configuration for the two OkHttpClients:
 *
 * Both clients perform strict certificate-chain validation against system +
 * bundled ISRG roots. The download client additionally relaxes hostname
 * matching for pure-IP-literal hosts that appear after multi-hop 302 redirects.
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
        val sslContext = javax.net.ssl.SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf(composite), null)
        return SslConfig(sslContext.socketFactory, composite)
    }

    // ── CompositeX509TrustManager ──────────────────────────────────────

    /**
     * Delegates to the system default [X509TrustManager]; on failure retries
     * with a custom store that includes bundled ISRG Root X1 & X2 certificates.
     */
    @SuppressLint("CustomX509TrustManager")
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

    // ── IpAwareHostnameVerifier (for @DownloadHttpClient) ──────────────

    /**
     * Falls back to accepting pure IP literals when standard hostname
     * verification fails.
     */
    class IpAwareHostnameVerifier : HostnameVerifier {
        override fun verify(hostname: String, session: SSLSession): Boolean {
            return okhttp3.internal.tls.OkHostnameVerifier.verify(hostname, session) || IpLiteralUtils.isIpLiteral(hostname)
        }
    }
}
