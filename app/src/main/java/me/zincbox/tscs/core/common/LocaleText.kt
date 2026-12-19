package me.zincbox.tscs.core.common

/** Selects the appropriate bilingual string based on user preference. */
fun chooseBilingual(lo: String, en: String, preferEnglish: Boolean): String =
    if (preferEnglish && en.isNotBlank()) en else lo
