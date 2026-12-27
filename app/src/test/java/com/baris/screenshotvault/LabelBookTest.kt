package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.SearchMeta
import com.baris.screenshotvault.core.text.NameBook
import com.baris.screenshotvault.core.text.Reading
import com.baris.screenshotvault.core.text.SearchConcept
import com.baris.screenshotvault.core.text.SearchName
import com.baris.screenshotvault.core.text.SmartSearch
import com.baris.screenshotvault.core.vision.LabelBook
import com.baris.screenshotvault.core.vision.StoredLabels
import com.baris.screenshotvault.core.vision.Summary
import com.baris.screenshotvault.domain.model.ContentFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelBookTest {
    private val turkish = book(true)
    private val other = book(false)

    private fun book(turkish: Boolean) = NameBook(
        LabelBook.entries.flatMap { entry ->
            entry.spellings.map { SearchName(it.joinToString(" "), SearchConcept(labels = entry.labels), divisible = false) }
        },
        turkish,
    )

    private fun image(id: Long, labels: String) =
        SearchMeta(id, null, null, false, ContentFormat.CAMERA_PHOTO, id, null, null, labels = labels)

    private val images = listOf(image(1, "beach:88 sunset:71"), image(2, "shoe:90"), image(3, "train:55"), image(4, "cat:93"))

    private fun find(query: String, book: NameBook): List<Long> =
        SmartSearch.rank(listOf(Reading(SmartSearch.parse(query, book), emptyList())), images, emptyList())

    @Test
    fun picturesAreFoundByWhatTheyShowInEveryLanguage() {
        listOf("plaj", "Strand", "plage", "playa", "praia", "pantai", "beach").forEach {
            assertEquals(it, listOf(1L), find(it, if (it == "plaj") turkish else other))
        }
        assertEquals(listOf(2L), find("ayakkabılar", turkish))
        assertEquals(listOf(1L), find("plajda", NameBook(emptyList(), true)).ifEmpty { find("plaj gün batımı", turkish) })
        assertEquals(emptyList<Long>(), find("plaj ayakkabı", turkish))
    }

    @Test
    fun whatTheModelIsNotSureOfIsNotFoundButNamedAsPossible() {
        assertEquals(emptyList<Long>(), find("tren", turkish))
        val summary = Summary.of("train:58 couch:80 monochrome:90", "tr")
        assertEquals(listOf("mobilya"), summary.seen)
        assertEquals(listOf("tren"), summary.maybe)
    }

    @Test
    fun everyLanguageHasEveryName() {
        LabelBook.entries.forEach { entry ->
            listOf("en", "tr", "de", "fr", "es", "pt", "id").forEach { assertTrue(entry.labels.toString(), entry.name(it).isNotBlank()) }
        }
        assertEquals(LabelBook.entries.size, LabelBook.entries.map { it.labels.first() }.distinct().size)
    }

    @Test
    fun labelsAreStoredSurestFirstAndReadBack() {
        val stored = StoredLabels.write(listOf("cat" to 0.6f, "couch" to 0.91f, "cat" to 0.72f, "lamp" to 0.3f))
        assertEquals("couch:91 cat:72", stored)
        assertEquals(listOf("couch"), StoredLabels.sure(stored, 80))
        assertEquals(emptyList<Pair<String, Int>>(), StoredLabels.read(null))
    }
}
