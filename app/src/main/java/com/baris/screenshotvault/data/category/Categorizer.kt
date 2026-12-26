package com.baris.screenshotvault.data.category

import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.data.image.ImageStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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
 * again after each of [RETRY_DELAYS_MS], then left for the next start of the app. This is kept in memory only.
 */
@Singleton
class Categorizer @Inject constructor(private val dao: ScreenshotDao, private val store: ImageStore) {
    /** Runs until cancelled. */
    suspend fun run(dispatcher: CoroutineDispatcher = Dispatchers.Default): Unit = withContext(dispatcher) {
        coroutineScope {
            // Null: the queue changed. An id: that image is due for another try. Only the loop below reads these.
            val events = Channel<Long?>(Channel.UNLIMITED)
            val setAside = mutableSetOf<Long>()
            val failures = mutableMapOf<Long, Int>()
            launch {
                dao.observeUnclassified(CategoryClassifier.VERSION).distinctUntilChanged().collect { events.send(null) }
            }
            for (due in events) {
                if (due != null) setAside -= due
                while (true) {
                    val batch = dao.unclassified(CategoryClassifier.VERSION).filterNot { it in setAside }.take(BATCH)
                    if (batch.isEmpty()) break
                    dao.ensureCategories()
                    for (id in batch) {
                        if (analyseOne(id)) {
                            failures -= id
                            continue
                        }
                        setAside += id
                        val failed = failures.getOrDefault(id, 0)
                        failures[id] = failed + 1
                        val wait = RETRY_DELAYS_MS.getOrNull(failed) ?: continue
                        launch {
                            delay(wait)
                            events.send(id)
                        }
                    }
                }
            }
        }
    }

    /** False if it has to be tried again later; nothing has been written then. */
    private suspend fun analyseOne(id: Long): Boolean = try {
        val row = dao.findById(id)
        if (row != null) {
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

    private companion object {
        const val BATCH = 50
        val RETRY_DELAYS_MS = listOf(60_000L, 5 * 60_000L, 30 * 60_000L)
    }
}
