package com.baris.screenshotvault

import android.content.res.Configuration
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.core.category.VisualConcept
import com.baris.screenshotvault.core.text.SearchConcept
import com.baris.screenshotvault.core.text.SmartSearch
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.feature.category.label
import com.baris.screenshotvault.feature.detail.tagLabelResource
import com.baris.screenshotvault.feature.search.ResourceSearchNames
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Whatever name the app shows for a category or a tag can also be typed into the search field. */
@RunWith(AndroidJUnit4::class)
class SearchNamesTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    private fun contextIn(language: String) = target.createConfigurationContext(
        Configuration(target.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) },
    )

    @Test
    fun everyNameIsUnderstoodInEveryLanguage() {
        listOf("en", "tr", "de", "es", "fr", "pt", "id").forEach { language ->
            val context = contextIn(language)
            val book = ResourceSearchNames(context).book()
            assertEquals(language == "tr", book.turkish)

            fun check(name: Int, matches: (SearchConcept) -> Boolean) {
                val text = context.getString(name)
                val query = SmartSearch.parse(text, book)
                assertTrue("$language: $text", query.concepts.isNotEmpty() && query.concepts.all(matches))
                assertTrue("$language: $text leaves ${query.rest}", query.rest.isEmpty())
            }
            CatalogCategory.entries.forEach { category -> check(category.label) { category in it.categories } }
            // "Bill" means every receipt, which includes the bills.
            Subcategory.entries.forEach { subcategory ->
                check(subcategory.label) { subcategory in it.subcategories || subcategory.category in it.categories }
            }
            (VisualConcept.entries.map { it.key } + CategoryClassifier.ATTRIBUTE_TAGS).forEach { key ->
                check(tagLabelResource(key)!!) { key in it.tags }
            }
        }
    }
}
