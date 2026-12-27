package com.baris.screenshotvault

import com.baris.screenshotvault.core.insight.Period
import com.baris.screenshotvault.core.insight.PeriodReader
import com.baris.screenshotvault.core.text.SearchText
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeriodReaderTest {
    private val today = LocalDate.of(2026, 12, 27) // A Sunday.

    private fun read(text: String): Pair<Int, Period>? {
        val tokens = SearchText.tokenize(text)
        return PeriodReader.at(tokens, 0, today)?.let { tokens.size - it.size to it.period }
    }

    @Test
    fun lastMonthInSevenLanguages() {
        val november = 0 to Period.month(YearMonth.of(2026, 11))
        listOf("geçen ay", "Geçen ayki", "last month", "letzten Monat", "le mois dernier", "el mes pasado", "mês passado", "bulan lalu", "1 ay önce", "vor 1 Monat", "hace 1 mes")
            .forEach { assertEquals(it, november, read(it)) }
    }

    @Test
    fun daysWeeksAndSpans() {
        assertEquals(0 to Period(today, today), read("bugün"))
        assertEquals(0 to Period(LocalDate.of(2026, 12, 21), today), read("bu hafta"))
        assertEquals(0 to Period(LocalDate.of(2026, 11, 28), today), read("son 30 gün"))
        assertEquals(0 to Period(LocalDate.of(2026, 11, 28), today), read("30 hari terakhir"))
        assertEquals(0 to Period(LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 24)), read("3 days ago"))
    }

    @Test
    fun monthsAndYears() {
        assertEquals(0 to Period.month(YearMonth.of(2025, 3)), read("Mart 2025'te"))
        assertEquals(0 to Period.month(YearMonth.of(2025, 3)), read("março de 2025"))
        assertEquals(0 to Period.month(YearMonth.of(2025, 8)), read("2025 ağustos"))
        assertEquals(0 to Period.month(YearMonth.of(2026, 10)), read("Ekim ayında"))
        assertEquals(1 to Period.year(2024), read("2024 fatura"))
        listOf("30 gün", "ay", "4821", "may", "son", "bu").forEach { assertNull(it, read(it)) }
    }
}
