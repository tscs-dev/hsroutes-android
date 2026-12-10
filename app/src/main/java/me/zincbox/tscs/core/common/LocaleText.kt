package me.zincbox.tscs.core.common

import kotlinx.serialization.Serializable

/** Bilingual text pair used throughout the BCS catalog. */
@Serializable
data class LocaleText(
    val lo: String = "",
    val en: String = ""
) {
    fun choose(preferEnglish: Boolean): String =
        if (preferEnglish && en.isNotBlank()) en else lo

    fun isBlank(): Boolean = lo.isBlank() && en.isBlank()
}
