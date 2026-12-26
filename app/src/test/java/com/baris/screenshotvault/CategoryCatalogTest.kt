package com.baris.screenshotvault

import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Category
import com.baris.screenshotvault.domain.model.Classification
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryCatalogTest {
    @Test
    fun oldIdsAndKeysStillMeanTheSame() = Category.entries.forEach {
        assertEquals(it.name, CatalogCategory.fromId(it.id)?.name)
        assertEquals(it.id, CatalogCategory.fromKey(it.key)?.id)
    }

    /** Fails on purpose if a new category becomes selectable before that is approved. */
    @Test
    fun onlyTheFirstNineCanBeChosen() {
        assertEquals((1L..9L).toList(), Category.entries.map { it.id })
    }

    @Test
    fun categoriesAreUniqueAndOtherIsLast() {
        val all = CatalogCategory.entries
        assertEquals((1L..14L).toList(), all.map { it.id }.sorted())
        assertEquals(14, all.map { it.key }.toSet().size)
        assertEquals(14, all.map { it.sortOrder }.toSet().size)
        assertTrue(all.all { it.id in CatalogCategory.BUILT_IN_IDS })
        assertEquals(CatalogCategory.OTHER, CatalogCategory.sorted.last())
    }

    @Test
    fun subcategoriesMatchTheirCategory() {
        val all = Subcategory.entries
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.key }.toSet().size)
        all.forEach {
            assertEquals(it.category.id, it.id / 100)
            assertTrue(it.id % 100 in 1..99)
            assertTrue(it.key.startsWith(it.category.key + "_"))
        }
        CatalogCategory.entries.forEach {
            assertEquals(it == CatalogCategory.OTHER, it.subcategories.isEmpty())
        }
    }

    @Test
    fun unclassifiedIsNotOther() {
        assertNull(Classification().category)
        assertNull(CatalogCategory.fromId(null))
        assertNull(CatalogCategory.fromKey("unknown"))
    }

    @Test
    fun formatIsIndependentOfCategory() {
        Classification(CatalogCategory.RECEIPTS, format = ContentFormat.SCAN)
        assertEquals(ContentFormat.UNKNOWN, ContentFormat.fromKey("something"))
    }

    @Test
    fun aSubcategoryNeedsItsOwnCategory() {
        listOf(null, CatalogCategory.FOOD).forEach { category ->
            assertThrows(IllegalArgumentException::class.java) {
                Classification(category, Subcategory.TRAVEL_FLIGHT)
            }
        }
    }
}
