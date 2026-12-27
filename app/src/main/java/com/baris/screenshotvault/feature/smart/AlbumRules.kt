package com.baris.screenshotvault.feature.smart

import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.Period
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.SearchFilters
import com.baris.screenshotvault.domain.model.SearchSort
import com.baris.screenshotvault.feature.search.SearchPeriod
import java.time.LocalDate

/**
 * What an image has to fulfil to be in an album; all of it has to hold. [text] is understood like a search. A [period]
 * moves with the calendar, [from] and [to] do not.
 */
data class AlbumRules(
    val text: String = "",
    val category: CatalogCategory? = null,
    val format: ContentFormat? = null,
    val document: DocumentType? = null,
    val period: SearchPeriod? = null,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val favoritesOnly: Boolean = false,
    val tags: Set<String> = emptySet(),
) {
    fun filters(today: LocalDate) = SearchFilters(
        category = category, format = format, favoritesOnly = favoritesOnly, tags = tags, document = document, sort = SearchSort.NEWEST,
        period = period?.of?.invoke(today)
            ?: if (from != null || to != null) Period(from ?: LocalDate.of(1970, 1, 1), to ?: LocalDate.of(9999, 12, 31)) else null,
    )

    /** Without a single rule an album would be the whole library. */
    val isEmpty: Boolean get() = this == AlbumRules(text = text) && text.isBlank()

    /** One rule per line, "name=value"; a tag has a line of its own. */
    fun write(): String = listOfNotNull(
        text.trim().replace('\n', ' ').ifEmpty { null }?.let { "text=$it" }, category?.let { "category=${it.key}" }, format?.let { "format=${it.key}" },
        document?.let { "document=${it.name}" }, period?.let { "period=${it.name}" }, from?.let { "from=$it" }, to?.let { "to=$it" },
        if (favoritesOnly) "favorites=1" else null,
    ).plus(tags.map { "tag=${it.replace('\n', ' ')}" }).joinToString("\n")

    companion object {
        /** A rule this version does not know is left out. */
        fun read(stored: String): AlbumRules {
            val lines = stored.lines().filter { '=' in it }.map { it.substringBefore('=') to it.substringAfter('=') }
            fun value(name: String) = lines.firstOrNull { it.first == name }?.second
            fun day(name: String) = value(name)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            return AlbumRules(
                value("text").orEmpty(), CatalogCategory.fromKey(value("category")), ContentFormat.entries.firstOrNull { it.key == value("format") },
                DocumentType.entries.firstOrNull { it.name == value("document") }, SearchPeriod.entries.firstOrNull { it.name == value("period") },
                day("from"), day("to"), value("favorites") == "1", lines.filter { it.first == "tag" }.map { it.second }.toSet(),
            )
        }
    }
}
