package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.NameCount
import com.baris.screenshotvault.core.database.OcrCounts
import com.baris.screenshotvault.core.database.VisualCounts
import com.baris.screenshotvault.feature.statistics.Months
import com.baris.screenshotvault.feature.statistics.Progress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatisticsTest {
    @Test
    fun monthsAreCountedByYearAndEmptyOnesAreZero() {
        val months = Months(listOf(NameCount("2025-02", 3), NameCount("2026-01", 5), NameCount("2026-12", 7)))
        assertEquals(listOf(2026 to 12, 2025 to 3), months.years)
        assertEquals(listOf(5, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 7), months.of(2026))
        assertEquals(12, months.of(1999).size)
        assertTrue(Months(emptyList()).years.isEmpty())
    }

    /** A date SQLite cannot make sense of must not take the screen down. */
    @Test
    fun aMonthThatIsNoneIsLeftOut() = assertEquals(emptyList<Pair<Int, Int>>(), Months(listOf(NameCount("2026-13", 1), NameCount("", 2))).years)

    @Test
    fun anImageIsAnalysedOnceBothSlowStepsAreThrough() {
        assertEquals(6, Progress(OcrCounts(10, 8, 1), VisualCounts(10, 4, 2), 0, 0).finished)
        assertEquals(9, Progress(OcrCounts(10, 8, 1), VisualCounts(10, 10, 0), 0, 0).finished)
    }
}
