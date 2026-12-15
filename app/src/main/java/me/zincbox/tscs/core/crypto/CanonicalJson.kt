package me.zincbox.tscs.core.crypto

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal

/**
 * Canonical JSON serialization for signature verification.
 *
 * Rules:
 * - [JsonObject]: keys sorted by Unicode code-point order, no whitespace.
 * - [JsonArray]: original element order preserved.
 * - Numbers: normalized via [BigDecimal.stripTrailingZeros] (trailing zeros removed,
 *   integer values have no decimal point, `-0` becomes `0`).
 * - Strings: standard JSON escaping.
 * - No extraneous whitespace anywhere.
 */
object CanonicalJson {

    fun canonicalize(element: JsonElement): String {
        val sb = StringBuilder()
        writeElement(sb, element)
        return sb.toString()
    }

    private fun writeElement(sb: StringBuilder, element: JsonElement) {
        when (element) {
            is JsonNull -> sb.append("null")
            is JsonPrimitive -> writePrimitive(sb, element)
            is JsonObject -> writeObject(sb, element)
            is JsonArray -> writeArray(sb, element)
        }
    }

    private fun writePrimitive(sb: StringBuilder, prim: JsonPrimitive) {
        if (prim.isString) {
            writeString(sb, prim.content)
        } else {
            val raw = prim.content
            when (raw) {
                "true", "false" -> sb.append(raw)
                else -> sb.append(normalizeNumber(raw))
            }
        }
    }

    private fun writeObject(sb: StringBuilder, obj: JsonObject) {
        sb.append('{')
        val sorted = obj.entries.sortedBy { it.key }
        sorted.forEachIndexed { i, (key, value) ->
            if (i > 0) sb.append(',')
            writeString(sb, key)
            sb.append(':')
            writeElement(sb, value)
        }
        sb.append('}')
    }

    private fun writeArray(sb: StringBuilder, arr: JsonArray) {
        sb.append('[')
        arr.forEachIndexed { i, element ->
            if (i > 0) sb.append(',')
            writeElement(sb, element)
        }
        sb.append(']')
    }

    private fun writeString(sb: StringBuilder, s: String) {
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u")
                        sb.append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    internal fun normalizeNumber(raw: String): String {
        return try {
            val bd = BigDecimal(raw).stripTrailingZeros()
            if (bd.signum() == 0) "0" else bd.toPlainString()
        } catch (_: NumberFormatException) {
            raw
        }
    }
}
