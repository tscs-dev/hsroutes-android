package me.zincbox.tscs.core.network

import android.net.InetAddresses
import android.os.Build

/**
 * Determines whether [host] is a numeric IP literal (IPv4 or IPv6)
 * **without triggering any DNS resolution**.
 *
 * - API 29+: delegates to [InetAddresses.isNumericAddress].
 * - API 26–28: pure syntax validation using regex patterns.
 */
object IpLiteralUtils {

    fun isIpLiteral(host: String): Boolean {
        if (host.isBlank()) return false
        val cleaned = host.removeSurrounding("[", "]")
        if (cleaned.isEmpty()) return false

        return if (Build.VERSION.SDK_INT >= 29) {
            InetAddresses.isNumericAddress(cleaned)
        } else {
            isIpLiteralSyntax(cleaned)
        }
    }

    /**
     * Pure syntax-based IP literal check; no Android API dependency.
     * Visible for unit testing on JVM.
     */
    internal fun isIpLiteralSyntax(host: String): Boolean =
        isIpv4Syntax(host) || isIpv6Syntax(host)

    private fun isIpv4Syntax(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            if (part.isEmpty() || part.length > 3) return false
            val n = part.toIntOrNull() ?: return false
            n in 0..255
        }
    }

    private fun isIpv6Syntax(host: String): Boolean {
        if (!host.contains(':')) return false
        val withoutZone = host.substringBefore('%')
        if (!withoutZone.matches(Regex("[0-9a-fA-F:.]+"))) return false
        val groups = withoutZone.split(':')
        if (groups.size < 3 || groups.size > 9) return false
        return true
    }
}
