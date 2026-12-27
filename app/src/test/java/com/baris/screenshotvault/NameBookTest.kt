package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.SearchMeta
import com.baris.screenshotvault.core.text.NameBook
import com.baris.screenshotvault.core.text.Reading
import com.baris.screenshotvault.core.text.SearchConcept
import com.baris.screenshotvault.core.text.SearchName
import com.baris.screenshotvault.core.text.SmartSearch
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** That the names really shown are understood is tested on a device, in every language. */
class NameBookTest {
    private val recipe = SearchConcept(subcategories = setOf(Subcategory.FOOD_RECIPE))
    private val order = SearchConcept(subcategories = setOf(Subcategory.SHOPPING_CART_ORDER))
    private val people = SearchConcept(setOf(CatalogCategory.PEOPLE_PETS))
    private val work = SearchConcept(setOf(CatalogCategory.WORK_EDUCATION))
    private val date = SearchConcept(tags = setOf("has_date"), incidental = true)

    private val turkish = NameBook(
        listOf(
            SearchName("Yemek tarifi", recipe),
            SearchName("Sepet veya sipariş", order),
            SearchName("İnsanlar ve evcil hayvanlar", people, divisible = false),
            SearchName("İş", work),
            SearchName("Tarih", date),
        ),
        turkish = true,
    )

    private fun meaning(query: String, names: NameBook = turkish) = SmartSearch.parse(query, names).concepts

    @Test
    fun aNameIsUnderstoodWholeInPartsAndInOtherForms() {
        listOf("yemek tarifi", "Yemek tarifleri").forEach { assertEquals(it, listOf(recipe), meaning(it)) }
        listOf("sepet veya sipariş", "sepetim", "siparişler").forEach { assertEquals(it, listOf(order), meaning(it)) }
        assertEquals(listOf(people), meaning("insanlar ve evcil hayvanlar"))
        // Who looks for a pet does not look for people.
        assertEquals(listOf("evcil"), SmartSearch.parse("evcil", turkish).rest)
    }

    @Test
    fun aShortNameHasToBeExact() {
        assertEquals(listOf(work), meaning("iş"))
        assertFalse(SmartSearch.parse("isim", turkish).understood)
    }

    @Test
    fun otherLanguagesHaveTheirOwnJoinersAndPlurals() {
        val german = NameBook(listOf(SearchName("Warenkorb oder Bestellung", order)), turkish = false)
        listOf("Warenkorb", "Bestellungen").forEach { assertEquals(it, listOf(order), meaning(it, german)) }
        assertFalse(SmartSearch.parse("Bestellunglar", german).understood)
    }

    @Test
    fun aNameOnlyAddsToWhatIsFoundWithoutIt() {
        val food = image(1, category = CatalogCategory.FOOD)
        val readings = listOf(
            Reading(SmartSearch.parse("yemek tarifi"), restHits = listOf(1)),
            Reading(SmartSearch.parse("yemek tarifi", turkish), restHits = emptyList()),
        )
        val filed = image(2, subcategory = Subcategory.FOOD_RECIPE)
        assertEquals(listOf(2L, 1L), SmartSearch.rank(readings, listOf(food, filed), emptyList()))
    }

    @Test
    fun whatManyImagesContainComesAfterTheText() {
        val images = listOf(image(2, tags = "has_date"), image(1))
        val reading = Reading(SmartSearch.parse("tarih", turkish), restHits = emptyList())
        assertEquals(listOf(1L, 2L), SmartSearch.rank(listOf(reading), images, textHits = listOf(1)))
    }

    @Test
    fun anAutomaticTagIsKnownByTheNameItIsShownUnder() {
        assertEquals(setOf("has_date"), turkish.tagsNamed(" TARİH "))
        assertEquals(emptySet<String>(), turkish.tagsNamed("Tarihler"))
        assertEquals(emptySet<String>(), NameBook.EMPTY.tagsNamed("Tarih"))
    }

    private fun image(
        id: Long,
        category: CatalogCategory? = null,
        subcategory: Subcategory? = null,
        tags: String? = null,
    ) = SearchMeta(id, category?.id, subcategory?.id, false, ContentFormat.UNKNOWN, id, tags, null)
}
