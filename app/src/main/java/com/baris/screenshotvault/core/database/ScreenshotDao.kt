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
}
