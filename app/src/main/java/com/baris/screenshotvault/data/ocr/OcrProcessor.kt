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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Works through the pending screenshots one at a time. */
@Singleton
class OcrProcessor @Inject constructor(
    private val dao: ScreenshotDao,
    private val engine: OcrEngine,
    private val gate: HeavyWorkGate,
) {
    private val running = Mutex()

    /** Processes up to [limit] images, fewer if [shouldPause] says so. True if more are still waiting. */
    suspend fun run(limit: Int, shouldPause: () -> Boolean = { false }): Boolean = running.withLock {
        try {
            dao.recoverInterrupted(MAX_ATTEMPTS)
            repeat(limit) {
                // Imports go first. The queue schedules recognition again when it stops.
                if (gate.importRunning()) return false
                val id = dao.nextPendingId() ?: return false
                if (shouldPause()) return true
                gate.exclusive { process(id) }
            }
            !gate.importRunning() && dao.nextPendingId() != null
        } finally {
            engine.release()
        }
    }

    private suspend fun process(id: Long) {
        if (dao.claim(id) == 0) return
        val uri = dao.findById(id)?.uri ?: return
        var complete: String? = null
        try {
            val text = engine.recognize(uri) { complete = it }
            withContext(NonCancellable) { save(id, text) }
        } catch (e: CancellationException) {
            // A fully read image is saved. An unfinished one goes back to the queue.
            withContext(NonCancellable) {
                val text = complete
                if (text != null) save(id, text) else dao.release(id)
            }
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
    }
}
