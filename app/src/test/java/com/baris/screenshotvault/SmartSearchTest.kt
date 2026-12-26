package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.SearchMeta
import com.baris.screenshotvault.core.text.SmartSearch
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartSearchTest {
    private fun image(
        id: Long,
        tags: String? = null,
        names: String? = null,
        category: CatalogCategory? = null,
        format: ContentFormat = ContentFormat.UNKNOWN,
    ) = SearchMeta(id, category?.id, null, false, format, id, tags, names)

    private fun find(query: String, images: List<SearchMeta>, text: List<Long> = emptyList(), rest: List<Long> = emptyList()) =
        SmartSearch.rank(SmartSearch.parse(query), images, text, rest)

    @Test
    fun turkishWordsAndEndingsReachStoredResults() {
        val images = listOf(image(1, tags = "visual_cat"), image(2, tags = "visual_dog"))
        assertEquals(listOf(1L), find("Kediler", images))
        assertEquals(listOf(2L), find("KÖPEK fotoğrafları", images))
        assertEquals(emptyList<Long>(), find("catalog", images))
    }

    @Test
    fun conceptResultsComeBeforeTextMatches() {
        val images = listOf(image(1), image(2, category = CatalogCategory.FOOD))
        assertEquals(listOf(2L, 1L), find("yemek", images, text = listOf(1)))
    }

    @Test
    fun theUsersOwnTagComesFirst() {
        val images = listOf(image(2, tags = "visual_cat"), image(1, names = "Kedi Pamuk"))
        assertEquals(listOf(1L, 2L), find("kedi", images))
    }

    @Test
    fun screenshotsOfSomethingNeedBoth() {
        val images = listOf(image(1, format = ContentFormat.SCREENSHOT), image(2))
        assertEquals(listOf(1L), find("Instagram ekran görüntüleri", images, rest = listOf(1, 2)))
    }

    @Test
    fun aQuotedPhraseIsLiteral() {
        assertFalse(SmartSearch.parse("\"kedi\"").understood)
        assertTrue(SmartSearch.parse("faturalar").understood)
    }
}
