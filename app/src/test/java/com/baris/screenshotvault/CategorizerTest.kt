package com.baris.screenshotvault

import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.core.database.AnalysisResult
import com.baris.screenshotvault.core.database.TagOnImage
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.domain.model.TagKind
import com.baris.screenshotvault.domain.model.TagSource
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.category.Categorizer
import com.baris.screenshotvault.data.ocr.OcrProcessor
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.SortOrder
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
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
    private val store = FakeStore()
    private val engine = FakeEngine().apply { texts[RECEIPT] = "Fatura No 1" }
    private val repository = DefaultScreenshotRepository(dao, FakeStore(), FakeScheduler())
    private val processor = OcrProcessor(dao, engine, HeavyWorkGate(FakeImportDao(dao)))

    private fun row() = dao.rows.value.single()

    private fun TestScope.startCategorizer() {
        backgroundScope.launch { Categorizer(dao, store).run(StandardTestDispatcher(testScheduler)) }
        runCurrent()
    }

    @Test
    fun aCategoryIsAssignedOnlyAfterTheTextHasBeenRead() = runTest {
        repository.importImage(RECEIPT)
        startCategorizer()
        assertNull(row().categoryId)

        processor.run(10)
        runCurrent()

        assertEquals(CatalogCategory.RECEIPTS.id, row().categoryId)
        assertFalse(row().categoryIsManual)
        assertEquals(1, dao.automaticWrites)
    }

    @Test
    fun aManualChoiceSurvivesClassification() = runTest {
        repository.importImage(RECEIPT)
        repository.setCategory(row().id, CatalogCategory.TRAVEL)
        startCategorizer()
        processor.run(10)
        runCurrent()

        assertEquals(CatalogCategory.TRAVEL.id, row().categoryId)
        assertTrue(row().categoryIsManual)
        assertEquals(0, dao.automaticWrites)
    }

    @Test
    fun theUserCanReturnToTheAutomaticCategory() = runTest {
        repository.importImage(RECEIPT)
        processor.run(10)
        repository.setCategory(row().id, CatalogCategory.FOOD)

        repository.recalculateCategory(row().id)

        assertEquals(CatalogCategory.RECEIPTS.id, row().categoryId)
        assertFalse(row().categoryIsManual)
    }

    @Test
    fun recalculatingWithoutTextLeavesItUncategorised() = runTest {
        repository.importImage(RECEIPT)
        repository.setCategory(row().id, CatalogCategory.FOOD)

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

        assertEquals(mapOf(CatalogCategory.RECEIPTS to 1), repository.observeCategoryCounts().first())
        val receipts = repository.observe(false, SortOrder.NEWEST, CatalogCategory.RECEIPTS).first()
        assertEquals(listOf(RECEIPT), receipts.map { it.uri })
        assertTrue(repository.observe(false, SortOrder.NEWEST, CatalogCategory.TRAVEL).first().isEmpty())
    }

    @Test
    fun oldAutomaticOtherIsAnalysedAgainAndAManualOneStays() = runTest {
        repository.importImage("file:///old.png")
        repository.importImage("file:///chosen.png")
        processor.run(10)
        val (old, chosen) = dao.rows.value.map { it.id }
        dao.writeCategory(old, CatalogCategory.OTHER.id, manual = false)
        repository.setCategory(chosen, CatalogCategory.OTHER)

        startCategorizer()

        assertNull(dao.findById(old)!!.categoryId)
        assertEquals(CatalogCategory.OTHER.id, dao.findById(chosen)!!.categoryId)
        assertTrue(dao.rows.value.all { it.classifierVersion == CategoryClassifier.VERSION })
    }

    @Test
    fun aManualSubcategorySurvivesAnalysis() = runTest {
        repository.importImage(RECEIPT)
        processor.run(10)
        repository.setCategory(row().id, CatalogCategory.HEALTH)
        repository.setSubcategory(row().id, CatalogCategory.HEALTH, Subcategory.HEALTH_LAB_RESULT)

        startCategorizer()

        assertEquals(CatalogCategory.HEALTH.id, row().categoryId)
        assertEquals(Subcategory.HEALTH_LAB_RESULT.id, row().subcategoryId)
    }

    @Test
    fun userTagsAndRemovedTagsStayWhileOldAutomaticTagsGo() = runTest {
        repository.importImage(RECEIPT)
        processor.run(10)
        val id = row().id
        dao.mergeTags(
            id,
            listOf(
                TagOnImage(null, "mine", TagKind.TOPIC, TagSource.USER, null, false),
                TagOnImage("topic_receipts", null, TagKind.TOPIC, TagSource.AUTO, 0.5f, true),
                TagOnImage("topic_travel", null, TagKind.TOPIC, TagSource.AUTO, 0.5f, false),
            ),
        )

        startCategorizer()

        val tags = dao.tagsOf(id)
        assertEquals(2, tags.size)
        assertTrue(tags.any { it.customName == "mine" && it.source == TagSource.USER })
        assertTrue(tags.single { it.key == "topic_receipts" }.isRemoved)
    }

    @Test
    fun aStaleResultIsNotWritten() = runTest {
        repository.importImage(RECEIPT)
        processor.run(10)
        val result = AnalysisResult(CatalogCategory.FOOD.id, null, 1f, ContentFormat.SCAN, emptyList(), 1)

        assertFalse(dao.applyAnalysis(row().id, "another text", result))

        assertNull(row().categoryId)
        assertEquals(0, row().classifierVersion)
    }

    @Test
    fun recognizersAreReleasedOncePerBatch() = runTest {
        repository.importImage(RECEIPT)
        repository.importImage("file:///empty.png")

        processor.run(10)

        assertEquals(2, engine.calls.size)
        assertEquals(1, engine.releases)
    }

    @Test
    fun anUnreachableImageStaysQueuedAndIsRetried() = runTest {
        repository.importImage(RECEIPT)
        processor.run(10)
        store.unavailable += RECEIPT

        startCategorizer()

        assertEquals(0, row().classifierVersion)
        assertNull(row().categoryId)
        assertEquals(1, store.exifReads.size)

        store.unavailable.clear()
        advanceTimeBy(60_001)
        runCurrent()

        assertEquals(CategoryClassifier.VERSION, row().classifierVersion)
        assertEquals(CatalogCategory.RECEIPTS.id, row().categoryId)
    }

    @Test
    fun retriesStopAfterTheLastDelay() = runTest {
        repository.importImage(RECEIPT)
        processor.run(10)
        store.unavailable += RECEIPT

        startCategorizer()
        advanceTimeBy(24 * 60 * 60_000L)
        runCurrent()

        assertEquals(4, store.exifReads.size)
    }

    @Test
    fun aFullBatchOfFailuresDoesNotHoldBackOlderImages() = runTest {
        repository.importImage(RECEIPT)
        repeat(50) { repository.importImage("file:///gone$it.png") }
        processor.run(100)
        repeat(50) { store.unavailable += "file:///gone$it.png" }

        startCategorizer()

        val receipt = dao.rows.value.single { it.uri == RECEIPT }
        assertEquals(CategoryClassifier.VERSION, receipt.classifierVersion)
        assertEquals(50, dao.rows.value.count { it.classifierVersion == 0 })
    }

    @Test
    fun textIsKeptWhenCancellationArrivesAfterTheLastPart() = runTest {
        repository.importImage(RECEIPT)
        engine.afterRead = { throw CancellationException() }

        runCatching { processor.run(10) }

        assertEquals("COMPLETED", row().ocrStatus)
        assertEquals("Fatura No 1", row().extractedText)
        assertEquals("fatura no 1", dao.index.value[row().id])
    }

    @Test
    fun anUnfinishedImageGoesBackToTheQueue() = runTest {
        repository.importImage(RECEIPT)
        engine.during = { throw CancellationException() }

        runCatching { processor.run(10) }

        assertEquals("PENDING", row().ocrStatus)
        assertEquals("", row().extractedText)
    }

    @Test
    fun anOutdatedSubcategoryChoiceIsRefused() = runTest {
        repository.importImage(RECEIPT)
        repository.setCategory(row().id, CatalogCategory.FOOD)

        val saved = repository.setSubcategory(row().id, CatalogCategory.HEALTH, Subcategory.HEALTH_LAB_RESULT)

        assertFalse(saved)
        assertNull(row().subcategoryId)
    }
}
