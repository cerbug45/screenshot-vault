package com.baris.screenshotvault

import kotlinx.coroutines.delay
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.data.ocr.OcrProcessor
import com.baris.screenshotvault.data.ocr.ReadFirst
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
    private val first = ReadFirst()
    private val processor = OcrProcessor(dao, engine, HeavyWorkGate(FakeImportDao(dao)), first)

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
    fun theImageTheUserLooksAtGoesFirst() = runTest {
        repeat(5) { repository.importImage("content://a/$it") }
        val wanted = dao.rows.value.first { it.uri == "content://a/2" }.id
        first.id = wanted
        processor.run(2)
        assertEquals("content://a/2", engine.calls.first())
        processor.run(10)
        assertEquals("each image is still read only once", 5, engine.calls.size)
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
    fun severalImagesAreReadAtOnceButEachOnlyOnce() = runTest {
        repeat(10) { repository.importImage("content://a/$it") }
        var open = 0
        var most = 0
        engine.during = {
            most = maxOf(most, ++open)
            delay(10)
            open--
        }
        assertFalse(processor.run(100, workers = { 3 }))
        assertEquals(3, most)
        assertEquals(10, engine.calls.toSet().size)
        assertEquals(10, engine.calls.size)
        assertTrue(dao.rows.value.all { it.ocrStatus == "COMPLETED" && it.ocrAttempts == 1 })
    }

    /** As when the device gets warm: what has been begun is finished, and then there is only one at a time. */
    @Test
    fun fewerWorkersOnTheWayAreRespected() = runTest {
        repeat(12) { repository.importImage("content://a/$it") }
        var open = 0
        var mostLater = 0
        engine.during = {
            open++
            if (engine.calls.size > 5) mostLater = maxOf(mostLater, open)
            delay(10)
            open--
        }
        assertFalse(processor.run(100, workers = { if (engine.calls.size < 3) 3 else 1 }))
        assertEquals(1, mostLater)
        assertEquals(12, engine.calls.size)
    }

    @Test
    fun allImagesBeingReadGoBackWhenTheWorkIsStopped() = runTest {
        repeat(5) { repository.importImage("content://a/$it") }
        engine.during = { awaitCancellation() }
        val job = launch { processor.run(100, workers = { 3 }) }
        while (engine.calls.size < 3) yield()
        job.cancelAndJoin()
        assertTrue(dao.rows.value.all { it.ocrStatus == "PENDING" && it.ocrAttempts == 0 })
        // Nothing holds the gate any longer, and the images are read the next time.
        engine.during = {}
        assertFalse(processor.run(100, workers = { 3 }))
        assertTrue(dao.rows.value.all { it.ocrStatus == "COMPLETED" })
    }

    @Test
    fun oneBadImageDoesNotStopTheOthers() = runTest {
        repeat(6) { repository.importImage("content://a/$it") }
        engine.failures["content://a/3"] = OutOfMemoryError()
        assertFalse(processor.run(100, workers = { 3 }))
        assertEquals(5, dao.rows.value.count { it.ocrStatus == "COMPLETED" })
        assertEquals(1, dao.rows.value.count { it.ocrStatus == "FAILED" })
    }

    @Test
    fun theModelsStayWhileMoreIsWaitingAndGoAtTheEnd() = runTest {
        repeat(3) { repository.importImage("content://a/$it") }
        assertTrue(processor.run(2))
        assertEquals(0, engine.releases)
        assertEquals(1, engine.rests)
        assertFalse(processor.run(2))
        assertEquals(1, engine.releases)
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

    @Test
    fun whatWasPostponedIsReadAgainOnceANewScriptTurnsUp() = runTest {
        repository.importImage(URI)
        processor.run(10)
        assertEquals("", row().extractedText)
        repository.importImage("content://second")
        engine.texts["content://second"] = "서울 날씨"
        engine.texts[URI] = "감사합니다"
        engine.worthRereading = listOf(URI)
        assertFalse(processor.run(10))
        assertEquals(setOf("서울 날씨", "감사합니다"), dao.rows.value.map { it.extractedText }.toSet())
    }

    private companion object {
        const val URI = "content://a/1"
    }
}
