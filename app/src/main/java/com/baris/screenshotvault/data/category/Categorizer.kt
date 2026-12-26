package com.baris.screenshotvault.data.category

import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.core.database.ScreenshotDao
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext

/**
 * Gives a category to every screenshot whose text has been read and that has none yet. It only watches the database,
 * so it covers new images, images read before categories existed and work cut short by a shutdown.
 */
@Singleton
class Categorizer @Inject constructor(private val dao: ScreenshotDao) {
    /** Runs until cancelled. */
    suspend fun run(dispatcher: CoroutineDispatcher = Dispatchers.Default) = withContext(dispatcher) {
        dao.observeUncategorized(BATCH)
            .distinctUntilChanged()
            .onEach { batch ->
                if (batch.isEmpty()) return@onEach
                dao.ensureCategories()
                batch.forEach { dao.setAutomaticCategory(it.id, CategoryClassifier.classify(it.extractedText).id) }
            }
            .collect()
    }

    private companion object {
        const val BATCH = 50
    }
}
