package com.baris.screenshotvault.core.database

import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.baris.screenshotvault.domain.model.CatalogCategory

@Database(
    entities = [SourceEntity::class, CategoryEntity::class, ScreenshotEntity::class, SearchHistoryEntity::class, ScreenshotFtsEntity::class,
        ImportBatchEntity::class, ImportItemEntity::class, TagEntity::class, ScreenshotTagEntity::class, VisualAnalysisEntity::class,
        ImagePrintEntity::class, DocumentEntity::class, SensitiveFindingEntity::class, SmartAlbumEntity::class, RelationEntity::class,
        ProductEntity::class, PriceEntryEntity::class, TripEntity::class, TripItemEntity::class, ReminderEntity::class,
        DismissalEntity::class, VaultItemEntity::class, CloudCopyEntity::class, CloudTaskEntity::class],
    version = 8,
    exportSchema = true,
)
@ColumnTypeConverters(ContentFormatConverter::class)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun screenshotDao(): ScreenshotDao
    abstract fun importDao(): ImportDao
    abstract fun insightDao(): InsightDao
    abstract fun organizerDao(): OrganizerDao
    abstract fun vaultDao(): VaultDao
    abstract fun lifeDao(): LifeDao
    abstract fun reminderDao(): ReminderDao
    abstract fun backupDao(): BackupDao
    abstract fun cloudDao(): CloudDao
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

/** v3 -> v4: the import queue. Only creates two tables; no existing table, row or index is touched. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `import_batch` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`sourceId` INTEGER, `createdAt` INTEGER NOT NULL, `state` TEXT NOT NULL, `repairOnly` INTEGER NOT NULL, " +
                "FOREIGN KEY(`sourceId`) REFERENCES `source`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
        )
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_import_batch_sourceId` ON `import_batch` (`sourceId`)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_import_batch_state` ON `import_batch` (`state`)")
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `import_item` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`batchId` INTEGER NOT NULL, `sourceUri` TEXT NOT NULL, `displayName` TEXT, `stagedUri` TEXT, " +
                "`status` TEXT NOT NULL, `error` TEXT, `attempts` INTEGER NOT NULL, " +
                "FOREIGN KEY(`batchId`) REFERENCES `import_batch`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_import_item_batchId` ON `import_item` (`batchId`)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_import_item_status` ON `import_item` (`status`)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_import_item_sourceUri` ON `import_item` (`sourceUri`)")
    }
}

/**
 * v4 -> v5: room for subcategories, classification details and tags. Adds four columns and two empty tables; no
 * existing value is changed and nothing is classified again.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `screenshot` ADD COLUMN `subcategoryId` INTEGER")
        connection.execSQL("ALTER TABLE `screenshot` ADD COLUMN `categoryConfidence` REAL")
        connection.execSQL("ALTER TABLE `screenshot` ADD COLUMN `classifierVersion` INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE `screenshot` ADD COLUMN `contentFormat` TEXT NOT NULL DEFAULT 'UNKNOWN'")
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `tag` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `key` TEXT, " +
                "`customName` TEXT, `kind` TEXT NOT NULL)",
        )
        connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_tag_key` ON `tag` (`key`)")
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `screenshot_tag` (`screenshotId` INTEGER NOT NULL, `tagId` INTEGER NOT NULL, " +
                "`source` TEXT NOT NULL, `confidence` REAL, `isRemoved` INTEGER NOT NULL DEFAULT 0, " +
                "PRIMARY KEY(`screenshotId`, `tagId`), " +
                "FOREIGN KEY(`screenshotId`) REFERENCES `screenshot`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`tagId`) REFERENCES `tag`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_screenshot_tag_tagId` ON `screenshot_tag` (`tagId`)")
    }
}

/** v5 -> v6: the state of visual analysis. Only creates one empty table; no existing data is touched. */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `visual_analysis` (`screenshotId` INTEGER NOT NULL, `version` INTEGER NOT NULL, " +
                "`attempts` INTEGER NOT NULL, `state` TEXT NOT NULL, `subcategoryId` INTEGER, `confidence` REAL, " +
                "PRIMARY KEY(`screenshotId`), " +
                "FOREIGN KEY(`screenshotId`) REFERENCES `screenshot`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
    }
}

/**
 * Puts the built-in category rows in place each time the database is opened, whether it is new or upgraded. IGNORE
 * leaves every existing row as it is.
 */
object BuiltInCategories : RoomDatabase.Callback() {
    override suspend fun onOpen(connection: SQLiteConnection) {
        connection.prepare("INSERT OR IGNORE INTO category (id, `key`, customName, color, isCustom) VALUES (?, ?, NULL, 0, 0)")
            .use { statement ->
                CatalogCategory.entries.forEach {
                    statement.bindLong(1, it.id)
                    statement.bindText(2, it.key)
                    statement.step()
                    statement.reset()
                }
            }
    }
}
