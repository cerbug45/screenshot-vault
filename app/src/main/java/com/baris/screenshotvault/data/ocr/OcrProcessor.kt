package com.baris.screenshotvault.data.ocr

import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.domain.model.ImportError
import com.baris.screenshotvault.domain.model.OcrError
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Works through the pending screenshots, as many at a time as the device can take. */
@Singleton
class OcrProcessor @Inject constructor(
    private val dao: ScreenshotDao,
    private val engine: OcrEngine,
    private val gate: HeavyWorkGate,
    private val first: ReadFirst = ReadFirst(),
) {
    private val running = Mutex()
    private val choosing = Mutex()

    /**
     * Processes up to [limit] images, fewer if [shouldPause] says so. [workers] is how many at once; if it goes down on the
     * way, the images already begun are finished first. True if more are still waiting.
     */
    suspend fun run(limit: Int, workers: () -> Int = { 1 }, shouldPause: () -> Boolean = { false }): Boolean = running.withLock {
        var more = false
        try {
            dao.recoverInterrupted(MAX_ATTEMPTS)
            val left = AtomicInteger(limit)
            val together = gate.Shared()
            val count = workers().coerceAtLeast(1)
            coroutineScope {
                repeat(count) { index ->
                    launch {
                        while (index == 0 || index < workers()) {
                            // Imports go first. The queue schedules recognition again when it stops.
                            if (gate.importRunning() || shouldPause() || left.getAndDecrement() <= 0) break
                            if (!together.enter { next() }) break
                        }
                    }
                }
            }
            more = !gate.importRunning() && dao.nextPendingId() != null
            more
        } finally {
            if (more) engine.rest() else engine.release()
        }
    }

    /** One at a time, so that no two workers go for the same image. */
    private suspend fun claimNext(): Long? = choosing.withLock {
        first.id?.let { if (dao.claim(it) > 0) return@withLock it }
        var id = dao.nextPendingId()
        while (id != null && dao.claim(id) == 0) id = dao.nextPendingId()
        id
    }

    /** Reads one image. False if none is waiting. */
    private suspend fun next(): Boolean {
        // An image must not stay claimed when the work is stopped, at whatever point that happens.
        var claimed: Long? = null
        var complete: String? = null
        try {
            withContext(NonCancellable) { claimed = claimNext() }
            val id = claimed ?: return false
            val uri = dao.findById(id)?.uri ?: return true
            read(id, uri) { complete = it }
        } catch (e: CancellationException) {
            // A fully read image is saved. An unfinished one goes back to the queue.
            withContext(NonCancellable) {
                val id = claimed
                val text = complete
                if (id != null) if (text != null) save(id, text) else dao.release(id)
            }
            throw e
        }
        return true
    }

    private suspend fun read(id: Long, uri: String, onRead: (String) -> Unit) {
        try {
            val text = engine.recognize(uri, onRead)
            withContext(NonCancellable) {
                save(id, text)
                engine.takeWorthRereading().chunked(REREAD_CHUNK).forEach { dao.readAgain(it) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ImageStoreException) {
            val error = if (e.error == ImportError.INACCESSIBLE) OcrError.INACCESSIBLE else OcrError.UNREADABLE
            dao.markFailed(id, error.name)
        } catch (e: OutOfMemoryError) {
            dao.markFailed(id, OcrError.UNREADABLE.name)
        } catch (e: Exception) {
            dao.markFailed(id, OcrError.UNKNOWN.name)
        } catch (e: LinkageError) {
            // A missing native model must show as a failure, never as "no text".
            dao.markFailed(id, OcrError.UNKNOWN.name)
        }
    }

    /** Text, status and search index are written in one transaction. */
    private suspend fun save(id: Long, text: String) {
        dao.saveText(id, text, SearchText.indexBody(text), System.currentTimeMillis())
    }

    private companion object {
        const val MAX_ATTEMPTS = 3

        /** SQLite takes a limited number of values in one statement. */
        const val REREAD_CHUNK = 500
    }
}
