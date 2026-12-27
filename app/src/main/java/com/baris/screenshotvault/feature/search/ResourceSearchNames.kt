package com.baris.screenshotvault.feature.search

import android.content.Context
import android.os.LocaleList
import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.core.category.VisualConcept
import com.baris.screenshotvault.core.insight.DocumentWords
import com.baris.screenshotvault.core.text.NameBook
import com.baris.screenshotvault.core.text.SearchConcept
import com.baris.screenshotvault.core.text.SearchName
import com.baris.screenshotvault.core.text.SearchNames
import com.baris.screenshotvault.core.vision.LabelBook
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.feature.category.label
import com.baris.screenshotvault.feature.detail.tagLabelResource
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** The names exactly as the screens show them. They are read again when the language changes. */
@Singleton
class ResourceSearchNames @Inject constructor(@ApplicationContext private val context: Context) : SearchNames {
    private class Cached(val locales: LocaleList, val book: NameBook, val wide: NameBook)

    @Volatile
    private var cached: Cached? = null

    override fun book(): NameBook = current().book

    override fun wideBook(): NameBook = current().wide

    private fun current(): Cached {
        val locales = context.resources.configuration.locales
        cached?.takeIf { it.locales == locales }?.let { return it }
        val turkish = locales[0]?.language == "tr"
        val names = names()
        val seen = LabelBook.entries.flatMap { entry ->
            entry.spellings.map { SearchName(it.joinToString(" "), SearchConcept(labels = entry.labels), divisible = false) }
        }
        val documents = DocumentWords.names.flatMap { (types, words) ->
            words.map { SearchName(it, SearchConcept(documents = types), divisible = false) }
        }
        return Cached(locales, NameBook(names, turkish), NameBook(names + seen + documents, turkish)).also { cached = it }
    }

    private fun names(): List<SearchName> {
        val categories = CatalogCategory.entries.map {
            SearchName(
                context.getString(it.label), SearchConcept(categories = setOf(it), tags = setOf("topic_${it.key}")),
                // "Food and recipes" and "People and pets" join things that are looked for separately.
                divisible = it != CatalogCategory.FOOD && it != CatalogCategory.PEOPLE_PETS,
            )
        }
        val subcategories = Subcategory.entries.map {
            SearchName(context.getString(it.label), SearchConcept(subcategories = setOf(it)))
        }
        val seen = VisualConcept.entries.mapNotNull { tag(it.key, incidental = false) }
        val contained = CategoryClassifier.ATTRIBUTE_TAGS.mapNotNull { tag(it, incidental = true) }
        return categories + subcategories + seen + contained
    }

    private fun tag(key: String, incidental: Boolean): SearchName? = tagLabelResource(key)?.let {
        SearchName(context.getString(it), SearchConcept(tags = setOf(key), incidental = incidental))
    }
}
