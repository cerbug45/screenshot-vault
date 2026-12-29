package com.baris.screenshotvault.data.insight

import android.content.Context
import com.baris.screenshotvault.core.database.OrganizerDao
import com.baris.screenshotvault.core.database.ReadingState
import com.baris.screenshotvault.core.database.RelationEntity
import com.baris.screenshotvault.core.insight.RelationFinder
import com.baris.screenshotvault.domain.model.TagSource
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

/** Remembers which state of the library was last looked through, so that a start with nothing new does no work. */
class InsightStamps @Inject constructor(@ApplicationContext context: Context) {
    private val store = context.getSharedPreferences("insight", Context.MODE_PRIVATE)

    operator fun get(name: String): String? = store.getString(name, null)

    operator fun set(name: String, value: String) = store.edit().putString(name, value).apply()
}

/** Finds out which images belong together, once everything waiting has been read. */
@Singleton
class RelationRunner @Inject constructor(private val dao: OrganizerDao, private val stamps: InsightStamps) {
    /** Runs until cancelled. */
    suspend fun run(dispatcher: CoroutineDispatcher = Dispatchers.Default): Unit = withContext(dispatcher) {
        dao.observeReading().distinctUntilChanged().conflate().collect { state ->
            val stamp = "${RelationFinder.VERSION}:$state"
            if (state.isFinished && stamps[NAME] != stamp) {
                relateAll()
                stamps[NAME] = stamp
            }
            delay(PAUSE_MS)
        }
    }

    suspend fun relateAll() {
        val images = mutableListOf<RelationFinder.Profile>()
        while (true) {
            val batch = dao.relationInputs(images.lastOrNull()?.id ?: 0, BATCH)
            if (batch.isEmpty()) break
            batch.mapTo(images) { RelationFinder.Profile(it) }
        }
        dao.replaceFoundRelations(
            RelationFinder.find(images).map { RelationEntity(it.first, it.second, it.kind.name, it.score, TagSource.AUTO) },
        )
    }

    private val ReadingState.isFinished get() = waiting == 0 && documents >= readImages

    private companion object {
        const val BATCH = 200
        const val PAUSE_MS = 1_000L
        const val NAME = "relations"
    }
}
