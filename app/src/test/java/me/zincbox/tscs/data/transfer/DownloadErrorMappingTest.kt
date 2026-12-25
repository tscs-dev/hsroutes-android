package me.zincbox.tscs.data.transfer

import me.zincbox.tscs.data.telemetry.DownloadErrorKind
import me.zincbox.tscs.data.telemetry.DownloadFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

class DownloadErrorMappingTest {

    @Test
    fun `http status maps to http keeping code retryable and detail`() {
        val failure = mapDownloadError(
            HttpStatusException(
                code = 503,
                message = "Service Unavailable",
                retryable = true,
                detail = "HTTP 503 Service Unavailable",
            )
        )
        assertEquals(DownloadErrorKind.HTTP, failure.kind)
        assertEquals(503, failure.http)
        assertEquals("HTTP 503 Service Unavailable", failure.detail)
        assertEquals("HTTP 503: Service Unavailable", failure.userMessage)
        assertTrue(failure.retryable)
    }

    @Test
    fun `http non-retryable status preserves retryable false`() {
        val failure = mapDownloadError(HttpStatusException(404, "missing", retryable = false, detail = "not found"))
        assertEquals(DownloadErrorKind.HTTP, failure.kind)
        assertEquals(404, failure.http)
        assertEquals(false, failure.retryable)
    }

    @Test
    fun `unified download exception maps by embedded failure`() {
        val cases = mapOf(
            DownloadErrorKind.DISK to "disk",
            DownloadErrorKind.CORRUPT to "corrupt",
            DownloadErrorKind.DEPLOY to "deploy",
        )
        for ((kind, detail) in cases) {
            val original = DownloadFailure(
                kind = kind,
                http = null,
                detail = detail,
                userMessage = "user-$detail",
                retryable = true,
            )
            val mapped = mapDownloadError(DownloadException(original, IOException("cause")))
            assertEquals(original, mapped)
        }
    }

    @Test
    fun `network and timeout exceptions map appropriately`() {
        val timeout = mapDownloadError(SocketTimeoutException("timeout"))
        assertEquals(DownloadErrorKind.TIMEOUT, timeout.kind)
        assertNull(timeout.http)
        assertTrue(timeout.retryable)

        val interrupted = mapDownloadError(InterruptedIOException("interrupted"))
        assertEquals(DownloadErrorKind.TIMEOUT, interrupted.kind)
        assertTrue(interrupted.retryable)

        val network = mapDownloadError(IOException("connection reset"))
        assertEquals(DownloadErrorKind.NETWORK, network.kind)
        assertTrue(network.userMessage.contains("IOException"))
        assertTrue(network.retryable)
    }

    @Test
    fun `unknown throwable maps to unknown`() {
        val failure = mapDownloadError(IllegalArgumentException("boom"))
        assertEquals(DownloadErrorKind.UNKNOWN, failure.kind)
        assertNull(failure.http)
        assertTrue(failure.retryable)
    }

    @Test
    fun `non-http detail is bounded to 16384 utf8 bytes`() {
        val failure = mapDownloadError(IOException("x".repeat(30_000)))
        val detail = failure.detail!!
        assertTrue(detail.toByteArray(Charsets.UTF_8).size <= 16384)
        assertTrue(detail.endsWith("\n...[truncated]"))
    }
}
