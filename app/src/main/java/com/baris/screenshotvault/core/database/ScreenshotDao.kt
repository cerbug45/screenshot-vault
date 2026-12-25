package com.baris.screenshotvault.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ScreenshotDao {
    @Insert
    suspend fun insert(screenshot: ScreenshotEntity): Long

    @Query("SELECT COUNT(*) FROM screenshot")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM screenshot WHERE isFavorite = 1")
    fun observeFavoriteCount(): Flow<Int>

    /** Favorites filtering and both sort directions in one query, so Room observes a single statement. */
    @Query(
        "SELECT * FROM screenshot WHERE (:favoritesOnly = 0 OR isFavorite = 1) ORDER BY " +
            "CASE WHEN :newestFirst = 1 THEN dateAdded END DESC, CASE WHEN :newestFirst = 0 THEN dateAdded END ASC, " +
            "CASE WHEN :newestFirst = 1 THEN id END DESC, CASE WHEN :newestFirst = 0 THEN id END ASC",
    )
    fun observeAll(favoritesOnly: Boolean, newestFirst: Boolean): Flow<List<ScreenshotEntity>>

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
}
