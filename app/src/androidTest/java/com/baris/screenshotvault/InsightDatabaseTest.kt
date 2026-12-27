package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.BuiltInCategories
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.core.insight.Period
import com.baris.screenshotvault.core.text.MatchReason
import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.insight.InsightRunner
import com.baris.screenshotvault.data.insight.StoredSearchHistory
import com.baris.screenshotvault.data.ocr.OcrScheduler
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.SearchFilters
import com.baris.screenshotvault.domain.model.SearchSort
import com.baris.screenshotvault.feature.search.ResourceSearchNames
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InsightDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder<VaultDatabase>(context)
        .setDriver(BundledSQLiteDriver())
        .addCallback(BuiltInCategories)
        .build()
    private val dao = database.screenshotDao()
    private val insights = database.insightDao()
    private val runner = InsightRunner(insights)
    private val repository = DefaultScreenshotRepository(
        dao, AndroidImageStore(context), object : OcrScheduler { override fun schedule() = Unit }, ResourceSearchNames(context),
    )

    @After
    fun close() = database.close()

    private suspend fun add(name: String, text: String, size: Long = 1): Long {
        val id = dao.insert(imageRow(name, size))
        assertTrue(dao.saveText(id, text, SearchText.indexBody(text), 1))
        return id
    }

    private val receipt = "MIGROS TİCARET A.Ş.\nTARİH: 14.11.2026 SAAT: 18:42\nFİŞ NO: 0042\nSÜT 1L *32,50\nTOPKDV *3,20\nTOPLAM *32,50 TL"

    @Test
    fun imagesAreCountedByTheMonthTheyAreFrom() = runBlocking {
        fun day(text: String) = LocalDate.parse(text).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        listOf("2026-11-03", "2026-11-20", "2025-02-28").forEach { dao.insert(imageRow(it, 1).copy(dateModified = day(it), dateAdded = day("2026-12-24"))) }
        // Without a date of its own an image counts for the day it was added.
        dao.insert(imageRow("none", 1).copy(dateModified = 0, dateAdded = day("2026-12-24")))
        assertEquals(listOf("2025-02" to 1, "2026-11" to 2, "2026-12" to 1), insights.observeMonths().first().map { it.name to it.images })
    }

    @Test
    fun textsAreReadOnceAndCorrectionsStay() = runBlocking {
        val id = add("a", receipt)
        val plain = add("b", "Merhaba, nasılsın?")
        runner.readAll()
        val read = insights.observeDocument(id).first()!!
        assertEquals("RECEIPT", read.type)
        assertEquals(3250L, read.totalMinor)
        assertEquals(LocalDate.of(2026, 11, 14).toEpochDay(), read.day)
        assertEquals("NONE", insights.observeDocument(plain).first()!!.type)
        assertEquals(0, insights.observeUnreadCount(read.version).first())

        insights.saveDocument(read.copy(merchant = "Benim marketim", isEdited = true))
        // Neither a newer version of the rules nor a new reading of the image touches it.
        insights.saveDocument(read)
        assertTrue(dao.saveText(id, "x", "x", 2))
        assertEquals("Benim marketim", insights.observeDocument(id).first()!!.merchant)
        // A text that was read again is, for one the user has not corrected.
        assertTrue(dao.saveText(plain, receipt, SearchText.indexBody(receipt), 2))
        assertNull(insights.observeDocument(plain).first())
        runner.readAll()
        assertEquals("RECEIPT", insights.observeDocument(plain).first()!!.type)
    }

    @Test
    fun searchKnowsDocumentsDaysAndSlips() = runBlocking {
        val november = add("nov", receipt, size = 5)
        val october = add("oct", receipt.replace("14.11.2026", "02.10.2026"), size = 9)
        val chat = add("chat", "Rezervasyon için mesaj at", size = 7)
        runner.readAll()

        suspend fun find(text: String, filters: SearchFilters = SearchFilters()) = repository.find(text, filters, 50).first()
        val found = find("kasım 2026 receipt")
        assertEquals(listOf(november), found.hits.map { it.screenshot.id })
        assertTrue(found.hits.single().reasons.any { it is MatchReason.Document })
        assertTrue(found.hits.single().reasons.any { it is MatchReason.On })

        val slip = find("rezervasyno")
        assertEquals("rezervasyon", slip.corrected)
        assertEquals(listOf(chat), slip.hits.map { it.screenshot.id })
        assertEquals("Rezervasyon için mesaj at", slip.hits.single().snippet)

        val span = SearchFilters(period = Period(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31)))
        assertEquals(listOf(october), find("", span).hits.map { it.screenshot.id })
        assertEquals(listOf(october, november), find("migros", SearchFilters(sort = SearchSort.LARGEST)).hits.map { it.screenshot.id })
        dao.writeCategory(october, CatalogCategory.TRAVEL.id, manual = true)
        assertEquals(listOf(october), find("migros", SearchFilters(category = CatalogCategory.TRAVEL)).hits.map { it.screenshot.id })
        assertTrue(find("").hits.isEmpty())
    }

    @Test
    fun historyKeepsTheLatestOfEachSearch() = runBlocking {
        val history = StoredSearchHistory(insights)
        history.remember("migros")
        Thread.sleep(2)
        history.remember("plaj")
        Thread.sleep(2)
        history.remember("migros")
        history.remember(" ")
        assertEquals(listOf("migros", "plaj"), history.observe().first())
        history.forget("migros")
        assertEquals(listOf("plaj"), history.observe().first())
        history.clear()
        assertTrue(history.observe().first().isEmpty())
    }
}
