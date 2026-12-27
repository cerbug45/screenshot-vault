package com.baris.screenshotvault

import com.baris.screenshotvault.core.insight.Intent
import com.baris.screenshotvault.core.insight.QuestionReader
import com.baris.screenshotvault.core.insight.Spending
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionReaderTest {
    private fun read(text: String) = QuestionReader.read(text, LocalDate.of(2026, 12, 27))

    @Test
    fun questionsAreTakenApart() {
        val find = read("Geçen ay aldığım ayakkabının faturası hangisiydi?")
        assertEquals(Intent.FIND, find.intent)
        assertEquals("gecen ay aldigim ayakkabinin faturasi", find.about)

        val sum = read("Bu ay markette ne kadar harcadım?")
        assertEquals(Intent.SUM, sum.intent)
        assertEquals(Spending.GROCERIES, sum.spending)
        assertEquals("bu ay", sum.about)

        val latest = read("En son uçuşum ne zaman?")
        assertEquals(Intent.WHEN, latest.intent)
        assertTrue(latest.latest)
        assertEquals("ucusum", latest.about)
        assertTrue(read("garantisi bitmek üzere olanlar").upcoming)
    }

    @Test
    fun aSpanOfTimeIsNotTheLastOne() {
        val question = read("son 30 gün fişler")
        assertFalse(question.latest)
        assertEquals("son 30 gun fisler", question.about)
    }

    @Test
    fun aFollowUpHasNothingToSearchFor() {
        listOf("Peki ne zaman?", "And when?", "Et quand ?", "Y cuándo", "Und wann?", "E quando?").forEach {
            assertEquals(it, Intent.WHEN, read(it).intent)
            assertEquals(it, "", read(it).about)
        }
    }

    @Test
    fun everyLanguageCanAskForASum() {
        listOf(
            "Geçen ay ne kadar harcadım?", "How much did I spend last month?", "Wie viel habe ich letzten Monat ausgegeben?", "¿Cuánto gasté el mes pasado?",
            "Combien ai-je dépensé le mois dernier ?", "Quanto gastei no mês passado?", "Berapa total pengeluaran bulan lalu?",
        ).forEach { assertEquals(it, Intent.SUM, read(it).intent) }
    }
}
