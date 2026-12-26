package com.baris.screenshotvault.core.database

import com.baris.screenshotvault.domain.model.Category
import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ScreenshotDao {
    @Insert
    suspend fun insert(screenshot: ScreenshotEntity): Long

    /** The new record and its queue item's completion are one write, so a finished item is never imported again. */
    @Transaction
    suspend fun insertImported(screenshot: ScreenshotEntity, itemId: Long) {
        insert(screenshot)
        completeImportItem(itemId)
    }

    @Query("UPDATE import_item SET status = 'IMPORTED', error = NULL WHERE id = :itemId")
    suspend fun completeImportItem(itemId: Long)

    @Query("SELECT status FROM import_item WHERE id = :itemId")
    suspend fun importItemStatus(itemId: Long): String?

    @Query("SELECT COUNT(*) FROM import_item WHERE sourceUri = :uri AND status IN ('PREPARING', 'PENDING', 'PROCESSING', 'FAILED')")
    suspend fun queuedUses(uri: String): Int

    @Query("UPDATE screenshot SET sourceId = :sourceId WHERE id = :id")
    suspend fun setSource(id: Long, sourceId: Long?)

    @Query("SELECT COUNT(*) FROM screenshot")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM screenshot WHERE isFavorite = 1")
    fun observeFavoriteCount(): Flow<Int>

    /** Favorites filtering and both sort directions in one query, so Room observes a single statement. */
    @Query(
        // Lists do not show recognised text, so it is not loaded for thousands of rows.
        "SELECT id, uri, sourceId, displayName, mimeType, fileSize, width, height, dateAdded, dateModified, " +
            "indexedAt, '' AS extractedText, categoryId, categoryIsManual, isFavorite, ocrStatus, ocrError, " +
            "contentHash, storageType, ocrAttempts, subcategoryId, categoryConfidence, classifierVersion, contentFormat " +
            "FROM screenshot WHERE (:favoritesOnly = 0 OR isFavorite = 1) " +
            "AND (:categoryId = 0 OR categoryId = :categoryId) ORDER BY " +
            "CASE WHEN :newestFirst = 1 THEN dateAdded END DESC, CASE WHEN :newestFirst = 0 THEN dateAdded END ASC, " +
            "CASE WHEN :newestFirst = 1 THEN id END DESC, CASE WHEN :newestFirst = 0 THEN id END ASC",
    )
    fun observeAll(favoritesOnly: Boolean, newestFirst: Boolean, categoryId: Long = 0): Flow<List<ScreenshotEntity>>

    // Categories. The rows use fixed ids, so inserting them again changes nothing.

    @Query("INSERT OR IGNORE INTO category (id, `key`, customName, color, isCustom) VALUES (:id, :key, NULL, 0, 0)")
    suspend fun insertCategory(id: Long, key: String)

    @Transaction
    suspend fun ensureCategories() {
        Category.entries.forEach { insertCategory(it.id, it.key) }
    }

    @Query(
        "SELECT id, extractedText FROM screenshot " +
            "WHERE ocrStatus = 'COMPLETED' AND categoryId IS NULL AND categoryIsManual = 0 ORDER BY id DESC LIMIT :limit",
    )
    fun observeUncategorized(limit: Int): Flow<List<TextToCategorize>>

    /** Never replaces a choice made by the user, even one made while the text was being classified. */
    @Query("UPDATE screenshot SET categoryId = :categoryId WHERE id = :id AND categoryIsManual = 0 AND ocrStatus = 'COMPLETED'")
    suspend fun setAutomaticCategory(id: Long, categoryId: Long)

    @Query("UPDATE screenshot SET categoryId = :categoryId, categoryIsManual = :manual WHERE id = :id")
    suspend fun writeCategory(id: Long, categoryId: Long?, manual: Boolean)

    @Query("SELECT categoryId, COUNT(*) AS count FROM screenshot WHERE categoryId IS NOT NULL GROUP BY categoryId")
    fun observeCategoryCounts(): Flow<List<CategoryCount>>

    @Query("SELECT * FROM screenshot WHERE id = :id")
    fun observeById(id: Long): Flow<ScreenshotEntity?>

    @Query("SELECT * FROM screenshot WHERE id = :id")
    suspend fun findById(id: Long): ScreenshotEntity?

    @Query("SELECT * FROM screenshot WHERE uri = :uri OR contentHash = :hash LIMIT 1")
    suspend fun findDuplicate(uri: String, hash: String): ScreenshotEntity?

    @Query("SELECT uri FROM screenshot")
    suspend fun allUris(): List<String>

    @Query("UPDATE screenshot SET uri = :uri, storageType = :storageType WHERE id = :id")
    suspend fun relink(id: Long, uri: String, storageType: String)

    @Query("UPDATE screenshot SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("DELETE FROM screenshot WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** The row and its index entry go together. */
    @Transaction
    suspend fun deleteWithIndex(id: Long) {
        deleteIndex(id)
        deleteById(id)
    }

    // OCR queue. The queue is the screenshot table itself, so it survives restarts.

    @Query("SELECT id FROM screenshot WHERE ocrStatus = 'PENDING' ORDER BY dateAdded DESC, id DESC LIMIT 1")
    suspend fun nextPendingId(): Long?

    @Query("SELECT COUNT(*) FROM screenshot WHERE ocrStatus IN ('PENDING', 'PROCESSING')")
    suspend fun unfinishedCount(): Int

    /** Returns 0 if another run claimed it first or it was deleted. */
    @Query("UPDATE screenshot SET ocrStatus = 'PROCESSING', ocrAttempts = ocrAttempts + 1 WHERE id = :id AND ocrStatus = 'PENDING'")
    suspend fun claim(id: Long): Int

    /** Hands back an image whose processing was stopped by the system; that is not a failed attempt. */
    @Query("UPDATE screenshot SET ocrStatus = 'PENDING', ocrAttempts = ocrAttempts - 1 WHERE id = :id AND ocrStatus = 'PROCESSING'")
    suspend fun release(id: Long)

    /** Rows left in PROCESSING belong to a process that died. */
    @Query(
        "UPDATE screenshot SET ocrError = CASE WHEN ocrAttempts >= :maxAttempts THEN 'UNKNOWN' ELSE NULL END, " +
            "ocrStatus = CASE WHEN ocrAttempts >= :maxAttempts THEN 'FAILED' ELSE 'PENDING' END " +
            "WHERE ocrStatus = 'PROCESSING'",
    )
    suspend fun recoverInterrupted(maxAttempts: Int)

    @Query("UPDATE screenshot SET ocrStatus = 'FAILED', ocrError = :error WHERE id = :id AND ocrStatus = 'PROCESSING'")
    suspend fun markFailed(id: Long, error: String)

    @Query("UPDATE screenshot SET ocrStatus = 'PENDING', ocrError = NULL, ocrAttempts = 0 WHERE id = :id AND ocrStatus = 'FAILED'")
    suspend fun retry(id: Long)

    @Query("UPDATE screenshot SET ocrStatus = 'PENDING', ocrError = NULL, ocrAttempts = 0 WHERE ocrStatus = 'FAILED'")
    suspend fun retryAllFailed()

    @Query(
        "UPDATE screenshot SET extractedText = :text, ocrStatus = 'COMPLETED', ocrError = NULL, indexedAt = :now " +
            "WHERE id = :id",
    )
    suspend fun markCompleted(id: Long, text: String, now: Long): Int

    @Query("INSERT INTO screenshot_fts (rowid, body) VALUES (:id, :body)")
    suspend fun insertIndex(id: Long, body: String)

    @Query("DELETE FROM screenshot_fts WHERE rowid = :id")
    suspend fun deleteIndex(id: Long)

    /** Saves the text and re-indexes it in one transaction. False if the screenshot was deleted meanwhile. */
    @Transaction
    suspend fun saveText(id: Long, text: String, indexBody: String, now: Long): Boolean {
        if (markCompleted(id, text, now) == 0) return false
        deleteIndex(id)
        insertIndex(id, indexBody)
        return true
    }

    /** [match] must come from SearchText.matchQuery, which quotes every term. It is bound, never concatenated. */
    @Query(
        "SELECT screenshot.* FROM screenshot_fts JOIN screenshot ON screenshot.id = screenshot_fts.rowid " +
            "WHERE screenshot_fts MATCH :match AND screenshot.ocrStatus = 'COMPLETED' " +
            "ORDER BY screenshot_fts.rank, screenshot.dateAdded DESC, screenshot.id DESC LIMIT :limit",
    )
    fun search(match: String, limit: Int): Flow<List<ScreenshotEntity>>

    @Query(
        "SELECT COUNT(*) AS total, " +
            "COALESCE(SUM(ocrStatus = 'COMPLETED'), 0) AS completed, " +
            "COALESCE(SUM(ocrStatus = 'FAILED'), 0) AS failed FROM screenshot",
    )
    fun observeOcrCounts(): Flow<OcrCounts>
}

data class OcrCounts(val total: Int, val completed: Int, val failed: Int)

data class TextToCategorize(val id: Long, val extractedText: String)

data class CategoryCount(val categoryId: Long, val count: Int)
