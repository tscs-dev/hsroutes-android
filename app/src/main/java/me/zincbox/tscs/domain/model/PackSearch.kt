package me.zincbox.tscs.domain.model

fun RichPack.matchesSearchQuery(rawQuery: String): Boolean {
    val q = rawQuery.trim()
    if (q.isEmpty()) return true

    fun matches(value: String): Boolean = value.contains(q, ignoreCase = true)

    val c = catalog
    if (matches(c.identifier)) return true
    if (matches(c.nameLo) || matches(c.nameEn) || matches(c.nameSa)) return true
    if (matches(c.originLo) || matches(c.originEn) || matches(c.originSa)) return true
    val u = uploader ?: return false
    return matches(u.nameLo) || matches(u.nameEn) || matches(u.nameSa)
}
