package me.zincbox.tscs.core.common

private val HIERARCHICAL_SCHEME =
    Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
private val NON_HIERARCHICAL_SCHEME =
    Regex("^(mailto|tel|sms|geo|market|intent):", RegexOption.IGNORE_CASE)

/**
 * Normalizes user/admin-provided external URLs:
 * - trims whitespace; blank -> null
 * - converts protocol-relative //host to https://host
 * - keeps explicit schemes (http://, https://, custom app schemes, mailto:, tel:, etc.)
 * - adds https:// for scheme-less web addresses (including host:port)
 */
fun normalizeExternalUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("//")) return "https:$trimmed"
    if (HIERARCHICAL_SCHEME.containsMatchIn(trimmed)) return trimmed
    if (NON_HIERARCHICAL_SCHEME.containsMatchIn(trimmed)) return trimmed
    return "https://$trimmed"
}
