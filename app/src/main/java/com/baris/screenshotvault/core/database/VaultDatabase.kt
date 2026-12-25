package com.baris.screenshotvault.core.database

import androidx.room3.Database
import androidx.room3.RoomDatabase

@Database(
    entities = [SourceEntity::class, CategoryEntity::class, ScreenshotEntity::class, SearchHistoryEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun screenshotDao(): ScreenshotDao
}
