package me.zincbox.tscs.domain.model

import me.zincbox.tscs.data.dto.CatalogPackageDto
import me.zincbox.tscs.data.dto.UploaderDto
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackSearchTest {

    private val basePack = RichPack(
        catalog = CatalogPackageDto(
            identifier = "org.example.route-pack",
            uploader = "uploader@example.com",
            nameLo = "中文线路",
            nameEn = "English Line",
            nameSa = "日本語ルート",
            originLo = "原作者甲",
            originEn = "Original Author",
            originSa = "原作者サ",
        ),
        uploader = UploaderDto(
            email = "uploader@example.com",
            nameLo = "上传者乙",
            nameEn = "Uploader Name",
            nameSa = "投稿者名",
        ),
        ugcPop = null,
        platformStates = emptyMap(),
    )

    @Test
    fun `blank query matches any pack`() {
        assertTrue(basePack.matchesSearchQuery(""))
        assertTrue(basePack.matchesSearchQuery("   \t "))
    }

    @Test
    fun `matches identifier names origin and uploader names`() {
        val queries = listOf(
            "org.example.route-pack",
            "中文线路",
            "English Line",
            "日本語ルート",
            "原作者甲",
            "Original Author",
            "原作者サ",
            "上传者乙",
            "Uploader Name",
            "投稿者名",
        )
        queries.forEach { query ->
            assertTrue("Expected match for '$query'", basePack.matchesSearchQuery(query))
        }
    }

    @Test
    fun `is case insensitive and trims query`() {
        assertTrue(basePack.matchesSearchQuery("  ENGLISH LINE  "))
        assertTrue(basePack.matchesSearchQuery("PACK"))
        assertTrue(basePack.matchesSearchQuery("  original author"))
    }

    @Test
    fun `null uploader still matches pack fields`() {
        val noUploader = basePack.copy(uploader = null)
        assertTrue(noUploader.matchesSearchQuery("English Line"))
        assertTrue(noUploader.matchesSearchQuery("Original Author"))
        assertFalse(noUploader.matchesSearchQuery("Uploader Name"))
    }

    @Test
    fun `does not match unrelated text or uploader email`() {
        assertFalse(basePack.matchesSearchQuery("no-such-pack"))
        assertFalse(basePack.matchesSearchQuery("uploader@example.com"))
    }
}
