package com.baris.screenshotvault

import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.category.Categorizer
import com.baris.screenshotvault.data.ocr.OcrProcessor
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Category
import com.baris.screenshotvault.domain.model.SortOrder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val RECEIPT = "file:///receipt.png"

class CategorizerTest {
    private val dao = FakeDao()
    private val engine = FakeEngine().apply { texts[RECEIPT] = "Fatura No 1" }
    private val repository = DefaultScreenshotRepository(dao, FakeStore(), FakeScheduler())
    private val processor = OcrProcessor(dao, engine, HeavyWorkGate(FakeImportDao(dao)))

    private fun row() = dao.rows.value.single()

    private fun TestScope.startCategorizer() {
        backgroundScope.launch { Categorizer(dao).run(StandardTestDispatcher(testScheduler)) }
        runCurrent()
    }

    @Test
    fun aCategoryIsAssignedOnlyAfterTheTextHasBeenRead() = runTest {
        repository.importImage(RECEIPT)
        startCategorizer()
        assertNull(row().categoryId)

        processor.run(10)
        runCurrent()

        assertEquals(Category.RECEIPTS.id, row().categoryId)
        assertFalse(row().categoryIsManual)
        assertEquals(1, dao.automaticWrites)
    }

    @Test
    fun aManualChoiceSurvivesClassification() = runTest {
        repository.importImage(RECEIPT)
        repository.setCategory(row().id, Category.TRAVEL)
        startCategorizer()
        processor.run(10)
        runCurrent()

        assertEquals(Category.TRAVEL.id, row().categoryId)
        assertTrue(row().categoryIsManual)
        assertEquals(0, dao.automaticWrites)
    }

    @Test
    fun theUserCanReturnToTheAutomaticCategory() = runTest {
        repository.importImage(RECEIPT)
        processor.run(10)
        repository.setCategory(row().id, Category.FOOD)

        repository.recalculateCategory(row().id)

        assertEquals(Category.RECEIPTS.id, row().categoryId)
        assertFalse(row().categoryIsManual)
    }

    @Test
    fun recalculatingWithoutTextLeavesItUncategorised() = runTest {
        repository.importImage(RECEIPT)
        repository.setCategory(row().id, Category.FOOD)

        repository.recalculateCategory(row().id)

        assertNull(row().categoryId)
        assertFalse(row().categoryIsManual)
    }

    @Test
    fun filteringAndCounts() = runTest {
        repository.importImage(RECEIPT)
        repository.importImage("file:///empty.png")
        processor.run(10)
        startCategorizer()

        assertEquals(mapOf(CatalogCategory.RECEIPTS to 1, CatalogCategory.OTHER to 1), repository.observeCategoryCounts().first())
        val receipts = repository.observe(false, SortOrder.NEWEST, Category.RECEIPTS).first()
        assertEquals(listOf(RECEIPT), receipts.map { it.uri })
        assertTrue(repository.observe(false, SortOrder.NEWEST, Category.TRAVEL).first().isEmpty())
    }
}
