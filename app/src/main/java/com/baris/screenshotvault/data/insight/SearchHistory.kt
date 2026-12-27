package com.baris.screenshotvault.data.insight

import com.baris.screenshotvault.core.database.InsightDao
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** The user's latest searches. They stay on the device and are not part of a backup. */
interface SearchHistory {
    fun observe(): Flow<List<String>>
    suspend fun remember(search: String)
    suspend fun forget(search: String)
    suspend fun clear()

    object None : SearchHistory {
        override fun observe() = flowOf(emptyList<String>())
        override suspend fun remember(search: String) = Unit
        override suspend fun forget(search: String) = Unit
        override suspend fun clear() = Unit
    }
}

class StoredSearchHistory @Inject constructor(private val dao: InsightDao) : SearchHistory {
    override fun observe(): Flow<List<String>> = dao.observeHistory(SHOWN)

    override suspend fun remember(search: String) {
        if (search.isBlank() || search.length > LONGEST) return
        dao.remember(search, System.currentTimeMillis())
        dao.trimHistory(KEPT)
    }

    override suspend fun forget(search: String) = dao.forgetSearch(search)

    override suspend fun clear() = dao.clearHistory()

    private companion object {
        const val SHOWN = 8
        const val KEPT = 50
        const val LONGEST = 100
    }
}
