package com.baris.screenshotvault.domain.model

import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.Period
import com.baris.screenshotvault.core.text.MatchReason

enum class SearchSort { RELEVANCE, NEWEST, OLDEST, LARGEST }

/** Narrows a search down; all of them have to hold. */
data class SearchFilters(
    val category: CatalogCategory? = null,
    val format: ContentFormat? = null,
    val favoritesOnly: Boolean = false,
    val period: Period? = null,
    /** Keys of built-in tags, see [tagKey], and names of the user's own; all of them have to be on the image. */
    val tags: Set<String> = emptySet(),
    val document: DocumentType? = null,
    val sort: SearchSort = SearchSort.RELEVANCE,
) {
    /** True if they alone choose images, so that nothing needs to be typed. */
    val choose: Boolean get() = category != null || format != null || favoritesOnly || period != null || tags.isNotEmpty() || document != null

    companion object {
        /** Tells a built-in tag from one the user has given the same name. */
        fun tagKey(key: String) = "#$key"
    }
}

/** [snippet] is the line of the image's text in which the words stand. */
data class SearchHit(val screenshot: Screenshot, val reasons: List<MatchReason>, val snippet: String?)

/** [corrected] is what was searched for instead, when what was typed found nothing. */
data class SearchOutcome(val hits: List<SearchHit>, val total: Int, val corrected: String? = null)
