package com.baris.screenshotvault

import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.importing.FolderSources
import com.baris.screenshotvault.data.importing.ImportProcessor
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.domain.model.ImportError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val TREE = "content://docs/tree/shots"

class ImportProcessorTest {
    private val dao = FakeDao()
    private val store = FakeStore()
    private val queue = FakeImportDao(dao)
    private val repository = DefaultScreenshotRepository(dao, store, FakeScheduler())
    private val processor = ImportProcessor(queue, store, repository, HeavyWorkGate(queue))

    private suspend fun import(vararg uris: String, sourceId: Long? = null, repairOnly: Boolean = false) {
        processor.enqueue(uris.toList(), sourceId, repairOnly)
        processor.prepare()
        while (processor.run(2)) Unit
    }

    private fun statuses() = queue.items.value.map { it.status }

    @Test
    fun aFailingFileIsTriedThreeTimesAndCanBeRetried() = runTest {
        store.errors["content://a/bad"] = ImportError.UNKNOWN
        import("content://a/bad", "content://a/good")
        assertEquals(listOf("FAILED", "IMPORTED"), statuses())
        assertEquals(3, queue.items.value.first().attempts)

        store.errors.clear()
        processor.retryFailed()
        processor.prepare()
        processor.run(10)
        assertEquals(listOf("IMPORTED", "IMPORTED"), statuses())
    }

    @Test
    fun runningAgainDoesNotImportFinishedItems() = runTest {
        processor.enqueue(listOf("content://a/1", "content://a/2"), null, false)
        processor.prepare()
        assertTrue(processor.run(1))
        processor.run(10)
        processor.run(10)
        assertEquals(2, dao.rows.value.size)
        assertEquals(listOf(1, 1), queue.items.value.map { it.attempts })
    }

    @Test
    fun anItemLeftByADeadProcessIsTakenUpAgain() = runTest {
        processor.enqueue(listOf("content://a/1"), null, false)
        processor.prepare()
        queue.claim(queue.items.value.single().id)
        processor.run(10)
        assertEquals(listOf("IMPORTED"), statuses())
    }

    @Test
    fun cancellingKeepsWhatWasImported() = runTest {
        store.ungrantable += "content://a/2"
        processor.enqueue(listOf("content://a/1", "content://a/2"), null, false)
        processor.prepare()
        processor.run(1)
        processor.cancel()
        processor.run(10)
        assertEquals(listOf("IMPORTED", "CANCELLED"), statuses())
        assertEquals(1, dao.rows.value.size)
        assertTrue(store.staged.isEmpty())
    }

    @Test
    fun runningOutOfSpacePausesWithoutUsingAnAttempt() = runTest {
        store.errors["content://a/1"] = ImportError.NO_SPACE
        import("content://a/1")
        assertEquals(listOf("PENDING"), statuses())
        assertEquals(0, queue.items.value.single().attempts)
        assertEquals("PAUSED", queue.batches.value.single().state)
    }

    @Test
    fun reconnectingKeepsFavoriteCategoryAndTextAndAddsNothing() = runTest {
        store.hashes["content://a/old"] = "h"
        store.hashes["content://a/new"] = "h"
        import("content://a/old")
        val id = dao.rows.value.single().id
        dao.saveText(id, "text", "text", 1)
        dao.setFavorite(id, true)
        dao.writeCategory(id, 3, manual = true)
        store.broken += "content://a/old"

        import("content://a/new", "content://a/other", repairOnly = true)

        val row = dao.rows.value.single()
        assertEquals("content://a/new", row.uri)
        assertEquals("text", row.extractedText)
        assertEquals("COMPLETED", row.ocrStatus)
        assertTrue(row.isFavorite && row.categoryIsManual)
        assertEquals(3L, row.categoryId)
    }

    @Test
    fun aFolderKeepsItsPermissionWhileARecordUsesIt() = runTest {
        val access = FakeFolderAccess()
        val folders = FolderSources(queue, access)
        val sourceId = folders.add(TREE)!!
        import("$TREE/document/1", sourceId = sourceId)

        folders.remove(sourceId)
        assertTrue(access.hasAccess(TREE))

        repository.delete(dao.rows.value.single().id)
        processor.dismiss()
        folders.releaseUnused()
        assertTrue(!access.hasAccess(TREE))
        assertTrue(queue.sources.value.isEmpty())
    }

    @Test
    fun aDamagedOrUnsupportedFileIsNotRetriedAndDoesNotStopTheOthers() = runTest {
        store.errors["content://a/bad.jpg"] = ImportError.CORRUPT
        store.errors["content://a/drawing.svg"] = ImportError.UNSUPPORTED_TYPE
        import("content://a/bad.jpg", "content://a/drawing.svg", "content://a/good.png")
        assertEquals(listOf("FAILED", "FAILED", "IMPORTED"), statuses())
        assertEquals(listOf(1, 1, 1), queue.items.value.map { it.attempts })

        processor.retryFailed()
        assertEquals(listOf("FAILED", "FAILED", "IMPORTED"), statuses())
    }

    @Test
    fun runningOutOfSpaceWhilePreparingPausesAndCanResume() = runTest {
        store.unpreparable["content://a/1"] = ImportError.NO_SPACE
        import("content://a/1")
        assertEquals("PAUSED", queue.batches.value.single().state)
        assertEquals(listOf("PREPARING"), statuses())

        store.unpreparable.clear()
        processor.resumePaused()
        processor.prepare()
        processor.run(10)
        assertEquals(listOf("IMPORTED"), statuses())
    }

    @Test
    fun retryUsesTheStagedCopyWhenTheOriginalIsGone() = runTest {
        store.ungrantable += "content://a/1"
        store.errors["file:///staging/1"] = ImportError.UNKNOWN
        import("content://a/1")
        assertEquals(listOf("FAILED"), statuses())

        store.errors.clear()
        store.unpreparable["content://a/1"] = ImportError.INACCESSIBLE
        processor.retryFailed()
        processor.prepare()
        processor.run(10)
        assertEquals(listOf("IMPORTED"), statuses())
    }
}
