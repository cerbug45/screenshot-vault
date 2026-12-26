package com.baris.screenshotvault.core.database

import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Database(
    entities = [SourceEntity::class, CategoryEntity::class, ScreenshotEntity::class, SearchHistoryEntity::class, ScreenshotFtsEntity::class],
    version = 3,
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

/**
 * v2 -> v3: the OCR attempt counter and the full-text index. Existing rows are not touched; they are still PENDING,
 * so the OCR queue picks them up and fills the index.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `screenshot` ADD COLUMN `ocrAttempts` INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `screenshot_fts` USING FTS5(`body`, tokenize=`ascii`)")
    }
}
