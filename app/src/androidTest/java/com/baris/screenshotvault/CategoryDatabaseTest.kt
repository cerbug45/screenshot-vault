package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.data.category.Categorizer
import com.baris.screenshotvault.domain.model.Category
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val NAME = "category-test.db"

/** A real database file, closed and opened again. */
@RunWith(AndroidJUnit4::class)
class CategoryDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun open() = Room.databaseBuilder<VaultDatabase>(context, NAME).setDriver(BundledSQLiteDriver()).build()

    @Before
    @After
    fun clean() {
        context.deleteDatabase(NAME)
    }

    /** A row as phase 3B left it: read, but never categorised. */
    private fun read(uri: String, text: String) = ScreenshotEntity(
        uri = uri, sourceId = null, displayName = uri, mimeType = "image/png", fileSize = 1, width = 1, height = 1,
        dateAdded = 1, dateModified = 1, indexedAt = 1, extractedText = text, categoryId = null,
        categoryIsManual = false, isFavorite = true, ocrStatus = "COMPLETED", ocrError = null, contentHash = uri,
    )

    @Test
    fun oldRecordsAreCategorisedAndAManualChoiceSurvivesReopening() = runBlocking {
        var database = open()
        var dao = database.screenshotDao()
        val receipt = dao.insert(read("a", "FATURA NO 7 KDV DAHİL"))
        val manual = dao.insert(read("b", "FATURA NO 8"))
        dao.ensureCategories()
        dao.writeCategory(manual, Category.TRAVEL.id, manual = true)

        val job = launch { Categorizer(dao).run() }
        withTimeout(10_000) { dao.observeUncategorized(10).first { it.isEmpty() } }
        job.cancelAndJoin()
        database.close()

        database = open()
        dao = database.screenshotDao()
        dao.ensureCategories() // Inserting the fixed rows again must not fail or duplicate them.
        val first = dao.findById(receipt)!!
        assertEquals(Category.RECEIPTS.id, first.categoryId)
        assertEquals("FATURA NO 7 KDV DAHİL", first.extractedText)
        assertTrue(first.isFavorite)

        dao.setAutomaticCategory(manual, Category.RECEIPTS.id)
        val second = dao.findById(manual)!!
        assertEquals(Category.TRAVEL.id, second.categoryId)
        assertTrue(second.categoryIsManual)

        val travel = dao.observeAll(false, newestFirst = true, categoryId = Category.TRAVEL.id).first()
        assertEquals(listOf(manual), travel.map { it.id })
        assertEquals(2, dao.observeCategoryCounts().first().sumOf { it.count })
        database.close()
    }
}
