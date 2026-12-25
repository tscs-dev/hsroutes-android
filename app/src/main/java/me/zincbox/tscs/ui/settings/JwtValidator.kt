package me.zincbox.tscs.ui.settings

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.util.Base64

internal object JwtValidator {

    sealed interface Result {
        data class Valid(val expiresAtEpochSeconds: Long) : Result
        data class Invalid(val reason: Reason) : Result
    }

    enum class Reason { MALFORMED, EXPIRED }

    fun validate(
        token: String,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    ): Result {
        val parts = token.trim().split('.')
        if (parts.size != 3 || parts.any { it.isEmpty() }) {
            return Result.Invalid(Reason.MALFORMED)
        }
        if (decodeJsonObject(parts[0]) == null) return Result.Invalid(Reason.MALFORMED)
        val payload = decodeJsonObject(parts[1]) ?: return Result.Invalid(Reason.MALFORMED)
        if (!isDecodable(parts[2])) return Result.Invalid(Reason.MALFORMED)

        val expElement = payload["exp"] ?: return Result.Invalid(Reason.MALFORMED)
        if (expElement !is JsonPrimitive || expElement.isString) {
            return Result.Invalid(Reason.MALFORMED)
        }
        val expiresAt = expElement.content.toLongOrNull() ?: return Result.Invalid(Reason.MALFORMED)
        if (expiresAt <= nowEpochSeconds) return Result.Invalid(Reason.EXPIRED)
        return Result.Valid(expiresAt)
    }

    private fun decodeJsonObject(segment: String): JsonObject? = try {
        val json = Base64.getUrlDecoder().decode(segment).toString(Charsets.UTF_8)
        Json.parseToJsonElement(json).jsonObject
    } catch (_: Exception) {
        null
    }

    private fun isDecodable(segment: String): Boolean = try {
        Base64.getUrlDecoder().decode(segment)
        true
    } catch (_: Exception) {
        false
    }
}
