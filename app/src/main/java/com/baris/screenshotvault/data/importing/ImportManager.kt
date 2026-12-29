package com.baris.screenshotvault.data.importing

import com.baris.screenshotvault.core.database.ImportCounts
import com.baris.screenshotvault.core.database.ImportDao
import com.baris.screenshotvault.core.database.ImportFailure
import com.baris.screenshotvault.data.ocr.OcrScheduler
import com.baris.screenshotvault.di.ApplicationScope
import com.baris.screenshotvault.domain.model.ImportError
import com.baris.screenshotvault.domain.model.ImportResult
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val SHOWN_FAILURES = 100

sealed interface ImportState {
    data object Idle : ImportState
    data class Running(val done: Int, val total: Int, val preparing: Boolean, val waiting: Boolean) : ImportState

    /** Stopped for lack of storage space. */
    data class Paused(val done: Int, val total: Int) : ImportState
    data class Finished(
        val imported: Int,
        val duplicates: Int,
        val failed: Int,
        val cancelled: Int,
        val failures: List<ImportResult.Failed>,
        /** Failures that trying again might fix. */
        val retryable: Int,
    ) : ImportState
}

/** What the screens talk to. The state comes from the database, so it is the same after a restart. */
@Singleton
class ImportManager @Inject constructor(
    private val repository: ScreenshotRepository,
    private val dao: ImportDao,
    private val processor: ImportProcessor,
    private val scheduler: ImportScheduler,
    private val folders: FolderSources,
    private val ocr: OcrScheduler,
    @ApplicationScope private val scope: CoroutineScope,
) {
    val state: StateFlow<ImportState> =
        combine(dao.observeCounts(), dao.observeFailures(SHOWN_FAILURES), ::toState)
            .stateIn(scope, SharingStarted.Eagerly, ImportState.Idle)

    init {
        scope.launch { runCatching { recover() } }
    }

    private suspend fun recover() {
        repository.removePreviewImports()
        repository.removeOrphans()
        processor.sweep()
        folders.releaseUnused()
        if (dao.openCount() > 0) scheduler.resume()
    }

    fun import(uris: List<String>, sourceId: Long? = null, repairOnly: Boolean = false) {
        scope.launch { importNow(uris, sourceId, repairOnly) }
    }

    /** Returns once everything is safely queued. */
    suspend fun importNow(uris: List<String>, sourceId: Long? = null, repairOnly: Boolean = false) {
        val wanted = uris.filterNot(::isPreviewUri)
        if (wanted.isEmpty()) return // The picker was cancelled, or only previews were handed over.
        processor.enqueue(wanted, sourceId, repairOnly)
        start()
    }

    private suspend fun start() {
        processor.prepare()
        scheduler.schedule()
    }

    fun retryFailed() {
        scope.launch {
            processor.retryFailed()
            start()
        }
    }

    fun resume() {
        scope.launch {
            processor.resumePaused()
            start()
        }
    }

    fun cancel() {
        scope.launch {
            scheduler.cancel()
            processor.cancel()
            ocr.schedule()
        }
    }

    fun dismiss() {
        scope.launch { processor.dismiss() }
    }

    private fun toState(counts: ImportCounts, failures: List<ImportFailure>): ImportState {
        val done = counts.total - counts.open
        return when {
            counts.total == 0 -> ImportState.Idle
            counts.open > 0 && counts.open == counts.paused -> ImportState.Paused(done, counts.total)
            counts.open > 0 -> ImportState.Running(
                done,
                counts.total,
                preparing = counts.preparing > 0,
                waiting = counts.processing == 0,
            )
            else -> ImportState.Finished(
                counts.imported,
                counts.duplicates,
                counts.failed,
                counts.cancelled,
                failures.map { failure ->
                    ImportResult.Failed(
                        ImportError.entries.firstOrNull { it.name == failure.error } ?: ImportError.UNKNOWN,
                        failure.name,
                    )
                },
                counts.retryable,
            )
        }
    }
}
