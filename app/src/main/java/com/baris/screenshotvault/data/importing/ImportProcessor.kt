package com.baris.screenshotvault.data.importing

import com.baris.screenshotvault.core.database.ImportBatchEntity
import com.baris.screenshotvault.core.database.ImportDao
import com.baris.screenshotvault.core.database.ImportItemEntity
import com.baris.screenshotvault.core.database.STORAGE_REFERENCE
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.data.image.Prepared
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.data.repository.QueuedImage
import com.baris.screenshotvault.domain.model.ImportError
import com.baris.screenshotvault.domain.model.ImportResult
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MAX_ATTEMPTS = 3

/** Works through the persistent import queue, one file at a time. Every step can safely be run again. */
@Singleton
class ImportProcessor @Inject constructor(
    private val dao: ImportDao,
    private val store: ImageStore,
    private val repository: DefaultScreenshotRepository,
    private val gate: HeavyWorkGate,
) {
    private val preparing = Mutex()
    private val processing = Mutex()

    suspend fun enqueue(uris: List<String>, sourceId: Long?, repairOnly: Boolean) {
        // The previous summary is replaced, unless work is still going on.
        if (dao.openCount() == 0) dismiss()
        dao.create(
            ImportBatchEntity(sourceId = sourceId, createdAt = System.currentTimeMillis(), state = "PREPARING", repairOnly = repairOnly),
            uris.map { ImportItemEntity(batchId = 0, sourceUri = it, displayName = null, stagedUri = null, status = "PREPARING", error = null, attempts = 0) },
        )
    }

    /** Secures access to newly queued files while the picker's temporary permission still holds. */
    suspend fun prepare() = preparing.withLock {
        val outOfSpace = mutableSetOf<Long>()
        for (item in dao.preparingItems()) {
            coroutineContext.ensureActive()
            if (item.batchId in outOfSpace) continue
            try {
                // A retried item may still have its copy, even if the original can no longer be opened.
                val prepared = item.stagedUri?.takeIf { store.hasStaged(it) }?.let { Prepared(it, item.displayName) }
                    ?: store.prepare(item.sourceUri)
                if (dao.markPrepared(item.id, prepared.stagedUri, prepared.displayName) == 0) {
                    // Cancelled meanwhile.
                    prepared.stagedUri?.let { store.deleteStaged(it) }
                    releaseSource(item)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImageStoreException) {
                val error = if (e.error == ImportError.INACCESSIBLE) ImportError.NEEDS_RESELECT else e.error
                if (error == ImportError.NO_SPACE) {
                    // Left unprepared, to be picked up again when the person resumes.
                    dao.pause(item.batchId)
                    outOfSpace += item.batchId
                } else {
                    dao.failPreparation(item.id, error.name)
                }
            } catch (e: Exception) {
                dao.failPreparation(item.id, ImportError.UNKNOWN.name)
            }
        }
        dao.activatePrepared()
    }

    /** Processes up to [limit] attempts. True if more can be done now. */
    suspend fun run(limit: Int): Boolean = processing.withLock {
        dao.recoverInterrupted(MAX_ATTEMPTS)
        var done = 0
        while (done < limit) {
            val next = dao.nextItem() ?: break
            if (dao.claim(next.id) == 0) continue
            done++
            gate.exclusive { process(next) }
        }
        dao.finishBatches()
        dao.nextItem() != null
    }

    private suspend fun process(item: ImportItemEntity) {
        val batch = dao.batch(item.batchId) ?: return
        val result = try {
            // Queued by an earlier version. The staged copy has no path, so the original address is asked.
            if (isPreviewUri(item.sourceUri)) ImportResult.Skipped else repository.importQueued(
                QueuedImage(item.id, item.stagedUri ?: item.sourceUri, item.displayName, batch.sourceId, batch.repairOnly),
            )
        } catch (e: CancellationException) {
            withContext(NonCancellable) { dao.release(item.id) }
            throw e
        }
        when (result) {
            ImportResult.Imported -> settle(item)
            ImportResult.Duplicate -> {
                dao.markDuplicate(item.id)
                settle(item)
            }
            ImportResult.Skipped -> {
                settle(item)
                dao.deleteItem(item.id)
            }
            ImportResult.Cancelled -> settle(item)
            is ImportResult.Failed -> if (result.error == ImportError.NO_SPACE) {
                dao.release(item.id)
                dao.pause(item.batchId)
            } else {
                dao.markFailed(item.id, result.error.name, if (result.error.permanent) 1 else MAX_ATTEMPTS)
            }
        }
    }

    suspend fun retryFailed() = dao.retryFailed()

    suspend fun resumePaused() = dao.resumePaused()

    /** Keeps what has been imported. */
    suspend fun cancel() {
        dao.cancelAll()
        // Waits for a file being written to be finished before anything it uses is removed.
        processing.withLock { dao.settledItems().forEach { settle(it) } }
    }

    /** Forgets finished batches, including their failures. */
    suspend fun dismiss() {
        val items = dao.finishedItems()
        dao.deleteFinishedBatches()
        for (item in items) {
            item.stagedUri?.let { store.deleteStaged(it) }
            releaseSource(item)
        }
    }

    /** Cleans up after a process that died. */
    suspend fun sweep() {
        preparing.withLock { store.removeStaged(dao.stagedInUse().toSet()) }
        dao.settledItems().forEach { releaseSource(it) }
    }

    private suspend fun settle(item: ImportItemEntity) {
        item.stagedUri?.let { store.deleteStaged(it) }
        releaseSource(item)
    }

    /** Gives a grant back only if no record and no other queued item opens the file with it. */
    private suspend fun releaseSource(item: ImportItemEntity) {
        if (dao.screenshotsWithUri(item.sourceUri) == 0 && dao.itemsNeeding(item.sourceUri, item.id) == 0) {
            store.discard(item.sourceUri, STORAGE_REFERENCE)
        }
    }
}
