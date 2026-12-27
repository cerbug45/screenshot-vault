package com.baris.screenshotvault.domain.model

import com.baris.screenshotvault.core.insight.Period
import com.baris.screenshotvault.core.text.MatchReason

enum class SearchSort { RELEVANCE, NEWEST, OLDEST, LARGEST }

/** Narrows a search down; all of them have to hold. */
data class SearchFilters(
    val category: CatalogCategory? = null,
    val format: ContentFormat? = null,
    val favoritesOnly: Boolean = false,
    val period: Period? = null,
    val sort: SearchSort = SearchSort.RELEVANCE,
) {
    /** True if they alone choose images, so that nothing needs to be typed. */
    val choose: Boolean get() = category != null || format != null || favoritesOnly || period != null
}

/** [snippet] is the line of the image's text in which the words stand. */
data class SearchHit(val screenshot: Screenshot, val reasons: List<MatchReason>, val snippet: String?)

/** [corrected] is what was searched for instead, when what was typed found nothing. */
data class SearchOutcome(val hits: List<SearchHit>, val total: Int, val corrected: String? = null)
