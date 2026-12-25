package com.baris.screenshotvault.core.database

import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Database(
    entities = [SourceEntity::class, CategoryEntity::class, ScreenshotEntity::class, SearchHistoryEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun screenshotDao(): ScreenshotDao
}

/** v1 -> v2: records who owns each file and indexes the gallery's sort column. Only adds; no data is touched. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `screenshot` ADD COLUMN `storageType` TEXT NOT NULL DEFAULT 'REFERENCE'")
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_screenshot_dateAdded` ON `screenshot` (`dateAdded`)")
    }
}
