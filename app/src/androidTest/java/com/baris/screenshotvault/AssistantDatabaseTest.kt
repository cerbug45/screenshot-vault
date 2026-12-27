package com.baris.screenshotvault

import android.content.res.Configuration
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.BuiltInCategories
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.core.insight.Money
import com.baris.screenshotvault.core.insight.Spending
import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.insight.ArchiveAssistant
import com.baris.screenshotvault.data.insight.Finding
import com.baris.screenshotvault.data.insight.InsightRunner
import com.baris.screenshotvault.data.ocr.OcrScheduler
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.feature.search.ResourceSearchNames
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssistantDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder<VaultDatabase>(context)
        .setDriver(BundledSQLiteDriver())
        .addCallback(BuiltInCategories)
        .build()
    private val dao = database.screenshotDao()
    private val today = LocalDate.of(2026, 12, 27)

    @After
    fun close() = database.close()

    private fun assistant(language: String): ArchiveAssistant {
        val spoken = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) })
        val names = ResourceSearchNames(spoken)
        val repository = DefaultScreenshotRepository(dao, AndroidImageStore(context), object : OcrScheduler { override fun schedule() = Unit }, names)
        return ArchiveAssistant(repository, database.insightDao(), names)
    }

    private suspend fun add(name: String, text: String): Long {
        val id = dao.insert(imageRow(name, size = name.hashCode().toLong() and 0xFFFF))
        assertTrue(dao.saveText(id, text, SearchText.indexBody(text), 1))
        return id
    }

    private suspend fun library(): Map<String, Long> {
        val ids = mapOf(
            "market" to add("market", "MIGROS TİCARET A.Ş.\nTARİH: 14.11.2026 SAAT: 18:42\nFİŞ NO: 0042\nSÜT 1L *32,50\nTOPLAM *32,50 TL"),
            "again" to add("again", "MIGROS TİCARET A.Ş.\nTARİH: 14.11.2026 SAAT: 18:42\nFİŞ NO: 0042\nSÜT 1L *32,50\nTOPLAM *32,50 TL"),
            "shoes" to add("shoes", "Adım Ayakkabı A.Ş.\nFATURA\nFatura No: AY-20261\nTarih 20.11.2026\nSpor ayakkabı 1.499,90 TL\nGenel Toplam 1.499,90 TL"),
            "flight" to add("flight", "BİNİŞ KARTI\nUçuş No TK 2408\nTarih 24 Ocak 2027 Saat 09:35\nKapı 12 Koltuk 14C\nPNR: K7QF2M"),
            "chat" to add("chat", "Yarın görüşelim mi?"),
        )
        InsightRunner(database.insightDao()).readAll()
        return ids
    }

    @Test
    fun answersAreReadOffTheDocumentsAndNameThem() = runBlocking {
        val ids = library()
        val assistant = assistant("tr")
        val shoes = assistant.answer("Geçen ay aldığım ayakkabının faturası hangisiydi?", null, today)
        assertEquals(listOf(ids["shoes"]), shoes.sources.map { it.screenshot.id })
        assertTrue(Finding.Total(listOf(Money(149_990, "TRY")), 1, null) in shoes.findings)

        val price = assistant.answer("Ne kadar tuttu?", shoes.asked, today)
        assertEquals(listOf<Finding>(Finding.Total(listOf(Money(149_990, "TRY")), 1, null)), price.findings)

        // The receipt photographed twice is one purchase.
        val month = assistant.answer("Geçen ay ne kadar harcadım?", null, today)
        assertEquals(listOf(Finding.Total(listOf(Money(153_240, "TRY")), 2, null), Finding.CountedOnce(1)), month.findings)
        val food = assistant.answer("Geçen ay markette ne kadar harcadım?", null, today)
        assertEquals(Finding.Total(listOf(Money(3_250, "TRY")), 1, Spending.GROCERIES), food.findings.first())

        val flight = assistant.answer("Uçuşum ne zaman?", null, today)
        assertEquals(listOf<Finding>(Finding.Day(LocalDate.of(2027, 1, 24), 9 * 60 + 35)), flight.findings)
        assertEquals(Finding.Images(5), assistant.answer("Arşivimde kaç görsel var?", null, today).findings.first())
    }

    @Test
    fun whatIsNotThereIsNotMadeUp() = runBlocking {
        val ids = library()
        val assistant = assistant("tr")
        assertEquals(listOf<Finding>(Finding.Nothing), assistant.answer("denizaltı kiraladım mı", null, today).findings)
        assertEquals(listOf<Finding>(Finding.NotUnderstood), assistant.answer("Hangisi?", null, today).findings)
        assertEquals(listOf<Finding>(Finding.NoAmount), assistant.answer("Yarın görüşelim ne kadar", null, today).findings)
        // The closest there is, and what it does not fit.
        val other = assistant.answer("helikopter faturası", null, today)
        assertEquals(Finding.LeftOut("helikopter"), other.findings.first())
        assertTrue(ids["chat"] !in other.sources.map { it.screenshot.id })
    }

    @Test
    fun theOfferedQuestionsWorkInEveryLanguage() = runBlocking {
        library()
        listOf("en", "tr", "de", "es", "fr", "pt", "id").forEach { language ->
            val spoken = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) })
            val assistant = assistant(language)
            suspend fun ask(id: Int) = assistant.answer(spoken.getString(id), null, today).findings
            assertTrue(language, ask(R.string.assistant_try_1).first() is Finding.Total)
            assertTrue(language, ask(R.string.assistant_try_2).first() is Finding.Day)
            assertEquals(language, Finding.Images(3), ask(R.string.assistant_try_3).first())
            assertEquals(language, Finding.Images(1), ask(R.string.assistant_try_4).first())
        }
    }
}
