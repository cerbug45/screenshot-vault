package com.baris.screenshotvault.domain.repository

import com.baris.screenshotvault.domain.model.ImageTag
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ImportResult
import com.baris.screenshotvault.domain.model.OcrProgress
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.SearchFilters
import com.baris.screenshotvault.domain.model.SearchOutcome
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.domain.model.Subcategory
import kotlinx.coroutines.flow.Flow

interface ScreenshotRepository {
    fun observe(favoritesOnly: Boolean, sort: SortOrder, category: CatalogCategory? = null): Flow<List<Screenshot>>

    /** The [limit] screenshots added last, newest first. */
    fun observeRecent(limit: Int): Flow<List<Screenshot>>

    /** The images behind [ids], in that order. At most a few thousand. */
    fun observeByIds(ids: Flow<List<Long>>): Flow<List<Screenshot>>
    fun observeCategoryCounts(): Flow<Map<CatalogCategory, Int>>

    /** A choice by the user, which automatic classification never replaces. */
    suspend fun setCategory(id: Long, category: CatalogCategory)

    /**
     * A choice by the user within the image's [category]; null means no subcategory. False, with nothing written,
     * if the image no longer has that category.
     */
    suspend fun setSubcategory(id: Long, category: CatalogCategory, subcategory: Subcategory?): Boolean

    /** Drops any manual choice and analyses the stored text again; without text the screenshot stays uncategorised. */
    suspend fun recalculateCategory(id: Long)
    fun observeById(id: Long): Flow<Screenshot?>

    /** Every tag of the image, removed ones included. A name both typed by the user and found is listed once. */
    fun observeTags(id: Long): Flow<List<ImageTag>>

    /** Ignores a blank name. The name of an automatic tag the image already has makes that tag the user's. */
    suspend fun addTag(id: Long, name: String)

    suspend fun removeTag(id: Long, tagId: Long)

    suspend fun restoreTag(id: Long, tagId: Long)
    /** Screenshots whose text matches [query], best first. Empty for a query with nothing to search for. */
    fun search(query: String, limit: Int): Flow<List<Screenshot>>

    /**
     * Like [search], but also understands when something was, says why each image was found and forgives a slip of the
     * finger. Without [text] the [filters] alone decide.
     */
    fun find(text: String, filters: SearchFilters, limit: Int): Flow<SearchOutcome>

    /** Everything [find] would return right now, without loading it. */
    suspend fun findIds(text: String, filters: SearchFilters = SearchFilters()): List<Long>
    fun observeOcrProgress(): Flow<OcrProgress>
    suspend fun retryOcr(id: Long)
    suspend fun retryFailedOcr()

    /** Queues anything not yet read or looked at, including screenshots imported before text search existed. */
    suspend fun resumeOcr()

    suspend fun importImage(uri: String): ImportResult
    suspend fun setFavorite(id: Long, favorite: Boolean)

    /** Removes the record and anything this app owns for it. Never deletes the user's original file. */
    suspend fun delete(id: Long)

    /** Cleans up app-owned files left behind if the process died half way through. */
    suspend fun removeOrphans()

    /**
     * Forgets previews that an earlier version imported from thumbnail or cache folders. Only the app's records go;
     * no file of the user's is touched. Favorites and images the user has categorised stay.
     */
    suspend fun removePreviewImports()
}
