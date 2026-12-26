package com.baris.screenshotvault.domain.repository

import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Category
import com.baris.screenshotvault.domain.model.ImportResult
import com.baris.screenshotvault.domain.model.OcrProgress
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.SortOrder
import kotlinx.coroutines.flow.Flow

interface ScreenshotRepository {
    fun observe(favoritesOnly: Boolean, sort: SortOrder, category: Category? = null): Flow<List<Screenshot>>
    fun observeCategoryCounts(): Flow<Map<CatalogCategory, Int>>

    /** A choice by the user, which automatic classification never replaces. */
    suspend fun setCategory(id: Long, category: Category)

    /** Drops any manual choice and classifies the text again; without text the screenshot stays uncategorised. */
    suspend fun recalculateCategory(id: Long)
    fun observeById(id: Long): Flow<Screenshot?>
    /** Screenshots whose text matches [query], best first. Empty for a query with nothing to search for. */
    fun search(query: String, limit: Int): Flow<List<Screenshot>>
    fun observeOcrProgress(): Flow<OcrProgress>
    suspend fun retryOcr(id: Long)
    suspend fun retryFailedOcr()

    /** Queues anything not yet read, including screenshots imported before text search existed. */
    suspend fun resumeOcr()

    suspend fun importImage(uri: String): ImportResult
    suspend fun setFavorite(id: Long, favorite: Boolean)

    /** Removes the record and anything this app owns for it. Never deletes the user's original file. */
    suspend fun delete(id: Long)

    /** Cleans up app-owned files left behind if the process died half way through. */
    suspend fun removeOrphans()
}
