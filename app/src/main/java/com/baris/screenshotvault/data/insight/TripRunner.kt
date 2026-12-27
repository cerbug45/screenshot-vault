package com.baris.screenshotvault.data.insight

import android.content.Context
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.LifeDao
import com.baris.screenshotvault.core.insight.Trips
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

/** Keeps the trips in step with the travel documents. */
@Singleton
class TripRunner @Inject constructor(@ApplicationContext private val context: Context, private val dao: LifeDao) {
    /** Runs until cancelled. */
    suspend fun run(dispatcher: CoroutineDispatcher = Dispatchers.Default): Unit = withContext(dispatcher) {
        dao.observeDocuments(Trips.types.map { it.name }).distinctUntilChanged().conflate().collect { documents ->
            val plan = Trips.plan(documents, dao.trips(), dao.tripItems(), context.getString(R.string.trip_unnamed))
            dao.saveTrips(plan.changed, plan.obsolete)
            // While a large library is being read, new tickets keep coming.
            delay(PAUSE_MS)
        }
    }

    private companion object {
        const val PAUSE_MS = 2_000L
    }
}
