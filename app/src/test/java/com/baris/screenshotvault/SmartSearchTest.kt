package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.SearchMeta
import com.baris.screenshotvault.core.text.Reading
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
        manual: Boolean = false,
        ownTags: String? = null,
    ) = SearchMeta(id, category?.id, null, manual, format, id, tags, names, ownTags)

    private fun find(query: String, images: List<SearchMeta>, text: List<Long> = emptyList(), rest: List<Long> = emptyList()) =
        SmartSearch.rank(listOf(Reading(SmartSearch.parse(query), rest)), images, text)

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
        val images = listOf(image(1, names = "Kedi"))
        assertEquals(listOf(1L), find("\"kedi\"", images))
        assertEquals(emptyList<Long>(), find("\"kediler\"", images))
    }

    @Test
    fun wordsThatOnlyLookAlikeAreNotUnderstood() {
        listOf("çatı", "çatlar", "doğu", "Doğu Anadolu", "kısım", "resmi", "fotokopi").forEach {
            assertFalse(it, SmartSearch.parse(it).understood)
            assertTrue(it, SmartSearch.parse(it).rest.isNotEmpty())
        }
        listOf("cats", "dog", "kedim", "yemeği", "köpeğim", "kişiler").forEach {
            assertTrue(it, SmartSearch.parse(it).understood)
        }
    }

    @Test
    fun theUsersOwnTagIsFoundInAnyForm() {
        val images = listOf(image(2, tags = "visual_cat"), image(1, names = "Kedi"))
        listOf("kedi", "kediler", "kedi fotoğrafları").forEach { assertEquals(it, listOf(1L, 2L), find(it, images)) }
        assertEquals(listOf(1L), find("ked", images))
        // Also when it is called like a kind of picture, whatever the image really is.
        assertEquals(listOf(3L), find("ekran görüntüsü", listOf(image(3, names = "Ekran görüntüsü"))))
        assertEquals(listOf(4L), find("fotoğraf", listOf(image(4, names = "Fotoğraf çekimi"))))
    }

    @Test
    fun aBuiltInTagTheUserDecidedOnCountsAsTheirs() {
        val images = listOf(image(2, tags = "visual_cat"), image(1, tags = "visual_cat has_date", ownTags = "visual_cat"))
        assertEquals(listOf(1L, 2L), find("kedi", images))
    }

    @Test
    fun anImageTheUserFiledElsewhereComesLast() {
        val images = listOf(
            image(4, tags = "visual_food", category = CatalogCategory.DOCUMENTS, manual = true),
            image(3),
            image(2, tags = "visual_food"),
            image(1, category = CatalogCategory.FOOD, manual = true),
        )
        assertEquals(listOf(1L, 2L, 3L, 4L), find("yemek", images, text = listOf(3)))
        // A cat has no category of its own, and an animal belongs to nature: neither is out of place.
        val cat = image(5, tags = "visual_cat", category = CatalogCategory.NATURE, manual = true)
        assertEquals(listOf(5L, 3L), find("kedi", images + cat, text = listOf(3)))
        assertEquals(listOf(5L, 3L), find("hayvan", images + cat, text = listOf(3)))
    }

    @Test
    fun askingForPhotosPutsScreenshotsLast() {
        val images = listOf(
            image(2, tags = "visual_food", format = ContentFormat.SCREENSHOT), image(1, tags = "visual_food"),
        )
        assertEquals(listOf(2L, 1L), find("yemek", images))
        assertEquals(listOf(1L, 2L), find("yemek fotoğrafları", images))
    }

    @Test
    fun screenshotsHaveManyNames() {
        listOf(
            "ekran görüntüleri", "ekran resmi", "Ekran resimleri", "ekran alıntısı", "screenshots", "screen shot",
            "Bildschirmfotos", "capturas de pantalla", "captura de ecrã", "captures d'écran", "tangkapan layar",
        ).forEach {
            val query = SmartSearch.parse(it)
            assertTrue(it, query.screenshotsOnly)
            assertTrue(it, query.rest.isEmpty())
        }
        assertFalse(SmartSearch.parse("ekran kartı").screenshotsOnly)
    }
}
