package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.Link
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.Period
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.feature.relation.connectedTo
import com.baris.screenshotvault.feature.search.SearchPeriod
import com.baris.screenshotvault.feature.smart.AlbumRules
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumRulesTest {
    @Test
    fun rulesComeBackAsTheyWere() {
        val rules = AlbumRules(
            "kahve = süt", CatalogCategory.RECEIPTS, ContentFormat.SCREENSHOT, DocumentType.RECEIPT, null,
            LocalDate.of(2026, 1, 2), LocalDate.of(2026, 3, 4), true, setOf("#visual_cat", "Bütçe"),
        )
        assertEquals(rules, AlbumRules.read(rules.write()))
        assertEquals(AlbumRules(text = "a"), AlbumRules.read("text=a\nfuture=1\ncategory=unknown"))
    }

    @Test
    fun anAlbumNeedsARule() {
        assertTrue(AlbumRules().isEmpty)
        assertTrue(AlbumRules(text = "  ").isEmpty)
        assertFalse(AlbumRules(text = "a").isEmpty)
        assertFalse(AlbumRules(favoritesOnly = true).isEmpty)
    }

    @Test
    fun aMovingPeriodFollowsTheCalendar() {
        val rules = AlbumRules(period = SearchPeriod.LAST_MONTH)
        assertEquals(Period(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)), rules.filters(LocalDate.of(2026, 12, 27)).period)
        assertEquals(Period(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)), rules.filters(LocalDate.of(2027, 1, 5)).period)
    }

    @Test
    fun theNetReachesOverOthers() {
        val links = listOf(Link(1, 2), Link(2, 3), Link(3, 4), Link(4, 5), Link(5, 6), Link(8, 9))
        assertEquals(listOf(3L, 4L), connectedTo(1, links))
        assertEquals(emptyList<Long>(), connectedTo(7, links))
    }
}
