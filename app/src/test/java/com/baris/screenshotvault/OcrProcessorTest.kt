package com.baris.screenshotvault

import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.data.ocr.OcrProcessor
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.domain.model.ImportError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrProcessorTest {
    private val dao = FakeDao()
    private val scheduler = FakeScheduler()
    private val engine = FakeEngine()
    private val repository = DefaultScreenshotRepository(dao, FakeStore(), scheduler)
    private val processor = OcrProcessor(dao, engine, HeavyWorkGate(FakeImportDao(dao)))

    private fun row() = dao.rows.value.single()

    @Test
    fun importQueuesAndProcessingSavesTheOriginalText() = runTest {
        engine.texts[URI] = "Merhaba DÜNYA"
        repository.importImage(URI)
        assertEquals("PENDING", row().ocrStatus)
        assertEquals(1, scheduler.scheduled)

        assertFalse(processor.run(10))

        assertEquals("COMPLETED", row().ocrStatus)
        assertEquals("Merhaba DÜNYA", row().extractedText)
        assertEquals("merhaba dunya", dao.index.value[row().id])
    }

    @Test
    fun anImageWithoutTextIsCompleted() = runTest {
        repository.importImage(URI)
        processor.run(10)
        assertEquals("COMPLETED", row().ocrStatus)
        assertEquals("", row().extractedText)
    }

    @Test
    fun failureIsRecordedAndCanBeRetried() = runTest {
        repository.importImage(URI)
        engine.failures[URI] = IllegalStateException()
        processor.run(10)
        assertEquals("FAILED", row().ocrStatus)
        assertEquals("UNKNOWN", row().ocrError)
        processor.run(10)
        assertEquals("a failed image is not retried on its own", 1, engine.calls.size)

        engine.failures.clear()
        engine.texts[URI] = "ok"
        repository.retryOcr(row().id)
        processor.run(10)
        assertEquals("COMPLETED", row().ocrStatus)
        assertNull(row().ocrError)
    }

    @Test
    fun inaccessibleImageSaysSo() = runTest {
        repository.importImage(URI)
        engine.failures[URI] = ImageStoreException(ImportError.INACCESSIBLE)
        processor.run(10)
        assertEquals("INACCESSIBLE", row().ocrError)
    }

    @Test
    fun parallelRunsReadEachImageOnce() = runTest {
        repeat(3) { repository.importImage("content://a/$it") }
        engine.during = { yield() }
        List(3) { async { processor.run(10) } }.awaitAll()
        assertEquals(3, engine.calls.size)
        processor.run(10)
        assertEquals("finished images are not read again", 3, engine.calls.size)
    }

    @Test
    fun batchLimitReportsRemainingWork() = runTest {
        repeat(3) { repository.importImage("content://a/$it") }
        assertTrue(processor.run(2))
        assertFalse(processor.run(2))
    }

    @Test
    fun aPauseLeavesTheRestInTheQueue() = runTest {
        repeat(3) { repository.importImage("content://a/$it") }
        assertTrue(processor.run(10) { engine.calls.size == 2 })
        assertEquals(2, engine.calls.size)
        assertEquals(1, dao.rows.value.count { it.ocrStatus == "PENDING" && it.ocrAttempts == 0 })

        assertFalse(processor.run(10))
        assertEquals(3, engine.calls.size)
    }

    @Test
    fun stoppedWorkGoesBackToTheQueue() = runTest {
        repository.importImage(URI)
        val started = CompletableDeferred<Unit>()
        engine.during = { started.complete(Unit); awaitCancellation() }
        val job = launch { processor.run(10) }
        started.await()
        assertEquals("PROCESSING", row().ocrStatus)
        job.cancelAndJoin()
        assertEquals("PENDING", row().ocrStatus)
        assertEquals(0, row().ocrAttempts)
    }

    @Test
    fun workLeftByADeadProcessIsResumedButNotForever() = runTest {
        repository.importImage(URI)
        dao.claim(row().id)
        processor.run(10)
        assertEquals("COMPLETED", row().ocrStatus)

        repository.importImage("content://a/crashes")
        val id = dao.rows.value.last().id
        repeat(3) {
            dao.claim(id)
            if (it < 2) dao.recoverInterrupted(3)
        }
        processor.run(10)
        assertEquals("FAILED", dao.findById(id)!!.ocrStatus)
    }

    @Test
    fun deletingWhileBeingReadLeavesNothingBehind() = runTest {
        repository.importImage(URI)
        engine.texts[URI] = "secret"
        engine.during = { repository.delete(row().id) }
        processor.run(10)
        assertTrue(dao.rows.value.isEmpty())
        assertTrue(dao.index.value.isEmpty())
    }

    @Test
    fun resumeSchedulesOnlyWhenSomethingWaits() = runTest {
        repository.resumeOcr()
        assertEquals(0, scheduler.scheduled)
        repository.importImage(URI)
        repository.resumeOcr()
        assertEquals(2, scheduler.scheduled)
    }

    @Test
    fun resumeAlsoStartsWhenOnlyPicturesWait() = runTest {
        // As after a restored backup: the text is there, but nothing has been looked at.
        dao.untriedVisual = 1
        repository.resumeOcr()
        assertEquals(1, scheduler.scheduled)
    }

    @Test
    fun tryingAgainCoversThePictureAsWell() = runTest {
        repository.retryOcr(7)
        repository.retryFailedOcr()
        assertEquals(listOf(7L, null), dao.visualRetries)
        assertEquals(2, scheduler.scheduled)
    }

    private companion object {
        const val URI = "content://a/1"
    }
}
