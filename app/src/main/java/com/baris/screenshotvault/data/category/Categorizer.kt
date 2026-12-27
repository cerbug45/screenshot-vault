package com.baris.screenshotvault.data.category

import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.core.database.QueuedImage
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.data.image.ImageStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Analyses every screenshot whose text has been read and that was not analysed by the current classifier version.
 * It only watches the database, so it covers new images, older results and work cut short by a shutdown.
 *
 * One that fails, mostly because its image is temporarily out of reach, is set aside so the others go on. It is tried
 * again after each of [RETRY_DELAYS_MS], then left for the next start of the app. A new URI starts it over at once.
 * This is kept in memory only.
 */
@Singleton
class Categorizer @Inject constructor(private val dao: ScreenshotDao, private val store: ImageStore) {
    /** Runs until cancelled. */
    suspend fun run(dispatcher: CoroutineDispatcher = Dispatchers.Default): Unit = withContext(dispatcher) {
        coroutineScope {
            // Only the loop below reads these, so it alone touches the two collections.
            val events = Channel<Event>(Channel.UNLIMITED)
            val setAside = mutableSetOf<Long>()
            val failures = mutableMapOf<Long, Failure>()
            launch {
                dao.observeUnclassified(CategoryClassifier.VERSION).distinctUntilChanged()
                    .collect { events.send(Event.Changed(it)) }
            }
            for (event in events) {
                when (event) {
                    is Event.Changed -> event.queue.forEach { image ->
                        val failure = failures[image.id]
                        if (failure?.uri != null && failure.uri != image.uri) {
                            failure.retry?.cancel()
                            failures -= image.id
                            setAside -= image.id
                        }
                    }
                    // A timer set for an earlier URI may already have fired; it no longer counts.
                    is Event.Due -> if (failures[event.id]?.uri == event.uri) setAside -= event.id
                }
                while (true) {
                    val batch = dao.unclassified(CategoryClassifier.VERSION).filterNot { it in setAside }.take(BATCH)
                    if (batch.isEmpty()) break
                    dao.ensureCategories()
                    for (id in batch) {
                        var uri: String? = null
                        if (analyseOne(id) { uri = it }) {
                            failures -= id
                            continue
                        }
                        setAside += id
                        val failed = failures[id]?.count ?: 0
                        val retry = RETRY_DELAYS_MS.getOrNull(failed)?.let { wait ->
                            val due = Event.Due(id, uri)
                            launch {
                                delay(wait)
                                events.send(due)
                            }
                        }
                        failures[id] = Failure(uri, failed + 1, retry)
                    }
                }
            }
        }
    }

    /** False if it has to be tried again later; nothing has been written then. [onUri] gets the URI that is tried. */
    private suspend fun analyseOne(id: Long, onUri: (String) -> Unit): Boolean = try {
        val row = dao.findById(id)
        if (row != null) {
            onUri(row.uri)
            val result = analyse(store, row.uri, row.displayName, row.mimeType, row.extractedText)
            // Refused only if the row was deleted or its text changed; the next round sees it as it is now.
            dao.applyAnalysis(id, row.extractedText, result)
        }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private sealed interface Event {
        class Changed(val queue: List<QueuedImage>) : Event
        class Due(val id: Long, val uri: String?) : Event
    }

    private class Failure(val uri: String?, val count: Int, val retry: Job?)

    private companion object {
        const val BATCH = 50
        val RETRY_DELAYS_MS = listOf(60_000L, 5 * 60_000L, 30 * 60_000L)
    }
}
