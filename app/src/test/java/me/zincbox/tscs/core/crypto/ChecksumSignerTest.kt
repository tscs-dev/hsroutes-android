package me.zincbox.tscs.core.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class ChecksumSignerTest {

    private fun makeDate(hourBucket: String): Date {
        val fmt = SimpleDateFormat("yyyyMMddHH", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.parse(hourBucket)!!
    }

    // ── Scene A: API checksum ──────────────────────────────────────

    @Test
    fun `signApi produces valid base64`() {
        val result = ChecksumSigner.signApi("test-uuid", makeDate("2024010100"))
        // Should be valid Base64
        val decoded = Base64.getDecoder().decode(result)
        assertEquals("MD5 produces 16 bytes", 16, decoded.size)
    }

    @Test
    fun `signApi is deterministic for same inputs`() {
        val date = makeDate("2024060112")
        val uuid = "00000000-0000-0000-0000-000000000000"
        val r1 = ChecksumSigner.signApi(uuid, date)
        val r2 = ChecksumSigner.signApi(uuid, date)
        assertEquals(r1, r2)
    }

    @Test
    fun `signApi differs for different UUIDs`() {
        val date = makeDate("2024010100")
        val r1 = ChecksumSigner.signApi("uuid-aaa", date)
        val r2 = ChecksumSigner.signApi("uuid-bbb", date)
        assertNotEquals(r1, r2)
    }

    @Test
    fun `signApi differs for different hours`() {
        val uuid = "test-uuid"
        val r1 = ChecksumSigner.signApi(uuid, makeDate("2024010100"))
        val r2 = ChecksumSigner.signApi(uuid, makeDate("2024010101"))
        assertNotEquals(r1, r2)
    }

    // ── Scene B: Download checksum ─────────────────────────────────

    @Test
    fun `signDownload produces valid base64`() {
        val result = ChecksumSigner.signDownload(
            packId = "test_pack", authorEmail = "author@test.com",
            uuid = "test-uuid", date = makeDate("2024010100")
        )
        val decoded = Base64.getDecoder().decode(result)
        assertEquals(16, decoded.size)
    }

    @Test
    fun `signDownload is deterministic`() {
        val date = makeDate("2024060112")
        val r1 = ChecksumSigner.signDownload("pk", "a@b.com", "uuid", date)
        val r2 = ChecksumSigner.signDownload("pk", "a@b.com", "uuid", date)
        assertEquals(r1, r2)
    }

    @Test
    fun `signDownload differs for different packIds`() {
        val date = makeDate("2024010100")
        val r1 = ChecksumSigner.signDownload("pack1", "a@b.com", "uuid", date)
        val r2 = ChecksumSigner.signDownload("pack2", "a@b.com", "uuid", date)
        assertNotEquals(r1, r2)
    }

    @Test
    fun `signDownload differs from signApi`() {
        val date = makeDate("2024010100")
        val uuid = "test-uuid"
        val api = ChecksumSigner.signApi(uuid, date)
        val dl = ChecksumSigner.signDownload("pack", "auth@e.com", uuid, date)
        assertNotEquals(api, dl)
    }

    // ── Verify exact algorithm by manual computation ───────────────

    @Test
    fun `signApi matches manual MD5 computation`() {
        val uuid = "abc"
        val date = makeDate("2024010100")
        // Input: "abc11451420240101001919.810"
        val input = "abc11451420240101001919.810"
        val expected = Base64.getEncoder().encodeToString(
            java.security.MessageDigest.getInstance("MD5")
                .digest(input.toByteArray(Charsets.UTF_8))
        )
        assertEquals(expected, ChecksumSigner.signApi(uuid, date))
    }

    @Test
    fun `signDownload matches manual MD5 computation`() {
        val date = makeDate("2024010100")
        // Input: "p1Ba@b.comCmyuuidS2024010100114514-1919.810"
        val input = "p1Ba@b.comCmyuuidS2024010100114514-1919.810"
        val expected = Base64.getEncoder().encodeToString(
            java.security.MessageDigest.getInstance("MD5")
                .digest(input.toByteArray(Charsets.UTF_8))
        )
        assertEquals(expected, ChecksumSigner.signDownload("p1", "a@b.com", "myuuid", date))
    }
}
