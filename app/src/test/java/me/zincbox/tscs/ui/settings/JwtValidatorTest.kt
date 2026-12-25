package me.zincbox.tscs.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class JwtValidatorTest {

    private val now = 1_700_000_000L

    @Test
    fun `accepts unexpired jwt with only exp claim`() {
        val token = jwt(payload = """{"exp":${now + 60}}""")

        val result = JwtValidator.validate(token, now)

        assertEquals(JwtValidator.Result.Valid(now + 60), result)
    }

    @Test
    fun `rejects expired jwt at expiration time`() {
        val token = jwt(payload = """{"exp":$now}""")

        val result = JwtValidator.validate(token, now)

        assertEquals(JwtValidator.Result.Invalid(JwtValidator.Reason.EXPIRED), result)
    }

    @Test
    fun `rejects missing exp claim`() {
        val token = jwt(payload = """{"sub":"user"}""")

        val result = JwtValidator.validate(token, now)

        assertEquals(JwtValidator.Result.Invalid(JwtValidator.Reason.MALFORMED), result)
    }

    @Test
    fun `rejects non-numeric exp claim`() {
        val token = jwt(payload = """{"exp":"${now + 60}"}""")

        val result = JwtValidator.validate(token, now)

        assertEquals(JwtValidator.Result.Invalid(JwtValidator.Reason.MALFORMED), result)
    }

    @Test
    fun `ignores claims other than exp`() {
        val token = jwt(payload = """{"sub":"user","aud":"hsroutes","exp":${now + 60}}""")

        val result = JwtValidator.validate(token, now)

        assertTrue(result is JwtValidator.Result.Valid)
    }

    @Test
    fun `rejects wrong segment count`() {
        val token = jwt(payload = """{"exp":${now + 60}}""").substringBeforeLast('.')

        val result = JwtValidator.validate(token, now)

        assertEquals(JwtValidator.Result.Invalid(JwtValidator.Reason.MALFORMED), result)
    }

    @Test
    fun `rejects empty signature segment`() {
        val parts = jwt(payload = """{"exp":${now + 60}}""").split('.')
        val token = "${parts[0]}.${parts[1]}."

        val result = JwtValidator.validate(token, now)

        assertEquals(JwtValidator.Result.Invalid(JwtValidator.Reason.MALFORMED), result)
    }

    @Test
    fun `rejects undecodable or non-object parts`() {
        val header = b64("""{"alg":"HS256"}""")
        val payload = b64("""{"exp":${now + 60}}""")
        val signature = b64("signature")

        assertEquals(
            JwtValidator.Result.Invalid(JwtValidator.Reason.MALFORMED),
            JwtValidator.validate("not-base64!.${payload}.${signature}", now),
        )
        assertEquals(
            JwtValidator.Result.Invalid(JwtValidator.Reason.MALFORMED),
            JwtValidator.validate("${header}.${payload}.not-base64!", now),
        )
        assertEquals(
            JwtValidator.Result.Invalid(JwtValidator.Reason.MALFORMED),
            JwtValidator.validate("${b64("[]")}.${payload}.${signature}", now),
        )
        assertEquals(
            JwtValidator.Result.Invalid(JwtValidator.Reason.MALFORMED),
            JwtValidator.validate("${header}.${b64("[]")}.${signature}", now),
        )
    }

    @Test
    fun `accepts surrounding whitespace`() {
        val token = "  ${jwt(payload = """{"exp":${now + 60}}""")}\n"

        assertTrue(JwtValidator.validate(token, now) is JwtValidator.Result.Valid)
    }

    private fun jwt(
        header: String = """{"alg":"HS256","typ":"JWT"}""",
        payload: String,
        signature: String = "signature",
    ): String = "${b64(header)}.${b64(payload)}.${b64(signature)}"

    private fun b64(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray())
}
