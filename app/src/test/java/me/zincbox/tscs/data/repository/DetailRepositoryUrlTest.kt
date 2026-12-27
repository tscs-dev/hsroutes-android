package me.zincbox.tscs.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailRepositoryUrlTest {

    @Test
    fun `pack identifier is encoded as one path segment`() {
        val id = "line/with?query#hash%percent 空格中文"

        val url = buildDetailUrl("https://api.example.com/prefix/", "packages", id)!!

        assertEquals(
            listOf("prefix", "v2", "mobile", "packages", id),
            url.pathSegments,
        )
        assertTrue(url.encodedPath.contains("%2F"))
        assertTrue(url.encodedPath.contains("%3F"))
        assertTrue(url.encodedPath.contains("%23"))
        assertTrue(url.encodedPath.contains("%25"))
        assertEquals(null, url.query)
        assertEquals(null, url.fragment)
    }

    @Test
    fun `uploader email is encoded as one path segment`() {
        val email = "first+last@example.com/a?b"

        val url = buildDetailUrl("https://api.example.com", "uploaders", email)!!

        assertEquals(listOf("v2", "mobile", "uploaders", email), url.pathSegments)
        assertTrue(url.encodedPath.contains("%2F"))
    }

    @Test
    fun `invalid base url is rejected instead of being concatenated`() {
        assertNull(buildDetailUrl("not a url", "packages", "line"))
    }
}
