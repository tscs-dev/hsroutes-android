package me.zincbox.tscs.core.common

/**
 * Semantic version comparator, backward-compatible with the legacy BCSC Version class.
 *
 * Supports optional non-numeric suffixes (e.g. "1.2.0-beta") which are stripped
 * before numeric comparison. Segments are compared left-to-right; missing segments
 * are treated as 0, so Version("1.0") == Version("1.0.0").
 */
class Version(raw: String) : Comparable<Version> {

    val raw: String = raw
    private val numericPart: String
    private val segments: List<Int>

    init {
        require(raw.isNotBlank()) { "Version string must not be blank" }
        numericPart = raw.split("-", limit = 2)[0]
        require(numericPart.matches(Regex("[0-9]+(\\.[0-9]+)*"))) {
            "Invalid version format: $raw"
        }
        segments = numericPart.split(".").map { it.toInt() }
    }

    override fun compareTo(other: Version): Int {
        val length = maxOf(segments.size, other.segments.size)
        for (i in 0 until length) {
            val thisPart = segments.getOrElse(i) { 0 }
            val otherPart = other.segments.getOrElse(i) { 0 }
            if (thisPart != otherPart) return thisPart.compareTo(otherPart)
        }
        return 0
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Version) return false
        return compareTo(other) == 0
    }

    override fun hashCode(): Int =
        segments.dropLastWhile { it == 0 }.hashCode()

    override fun toString(): String = raw

    /** Returns the numeric portion without suffix, e.g. "1.2.0" from "1.2.0-beta". */
    fun get(): String = numericPart
}
