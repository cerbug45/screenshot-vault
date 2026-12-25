package com.baris.screenshotvault.data.importing

import android.content.Context
import com.baris.screenshotvault.di.ApplicationScope
import com.baris.screenshotvault.domain.model.ImportResult
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ImportState {
    data object Idle : ImportState
    data class Running(val done: Int, val total: Int) : ImportState
    data class Finished(val imported: Int, val duplicates: Int, val failures: List<ImportResult.Failed>) : ImportState

    /** The process died during the previous import. */
    data object Interrupted : ImportState
}

/** Remembers across process death that an import was under way. */
interface ImportJournal {
    var running: Boolean
}

class PreferencesImportJournal @Inject constructor(@ApplicationContext context: Context) : ImportJournal {
    private val preferences = context.getSharedPreferences("import", Context.MODE_PRIVATE)
    override var running: Boolean
        get() = preferences.getBoolean("running", false)
        set(value) = preferences.edit().putBoolean("running", value).apply()
}

@Singleton
class ImportManager @Inject constructor(
    private val repository: ScreenshotRepository,
    private val journal: ImportJournal,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow<ImportState>(if (journal.running) ImportState.Interrupted else ImportState.Idle)
    val state: StateFlow<ImportState> = mutableState.asStateFlow()

    private val lock = Any()
    private val queue = ArrayDeque<String>()
    private var active = false

    init {
        journal.running = false
        scope.launch { runCatching { repository.removeOrphans() } }
    }

    /** A second selection made while importing joins the running batch. */
    fun import(uris: List<String>) {
        if (uris.isEmpty()) return // The picker was cancelled.
        synchronized(lock) {
            queue.addAll(uris)
            val running = mutableState.value as? ImportState.Running
            if (active && running != null) {
                mutableState.value = running.copy(total = running.total + uris.size)
                return
            }
            active = true
            journal.running = true
            mutableState.value = ImportState.Running(0, uris.size)
        }
        scope.launch { drain() }
    }

    private suspend fun drain() {
        var imported = 0
        var duplicates = 0
        val failures = mutableListOf<ImportResult.Failed>()
        while (true) {
            val next = synchronized(lock) {
                queue.removeFirstOrNull() ?: run {
                    active = false
                    journal.running = false
                    mutableState.value = ImportState.Finished(imported, duplicates, failures.toList())
                    null
                }
            } ?: return
            when (val result = repository.importImage(next)) {
                ImportResult.Imported -> imported++
                ImportResult.Duplicate -> duplicates++
                is ImportResult.Failed -> failures += result
            }
            synchronized(lock) {
                val running = mutableState.value as? ImportState.Running ?: return@synchronized
                mutableState.value = running.copy(done = running.done + 1)
            }
        }
    }

    fun dismiss() = synchronized(lock) {
        if (mutableState.value !is ImportState.Running) mutableState.value = ImportState.Idle
    }
}
