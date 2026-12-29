package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.MIGRATION_1_2
import com.baris.screenshotvault.core.database.MIGRATION_2_3
import com.baris.screenshotvault.core.database.MIGRATION_3_4
import com.baris.screenshotvault.core.database.MIGRATION_4_5
import com.baris.screenshotvault.core.database.MIGRATION_5_6
import com.baris.screenshotvault.core.database.MIGRATION_6_7
import com.baris.screenshotvault.core.database.MIGRATION_7_8
import com.baris.screenshotvault.core.database.VaultDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Version 1, copied from schemas/.../1.json. */
private val VERSION_1 = listOf(
    """CREATE TABLE IF NOT EXISTS `source` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `treeUri` TEXT NOT NULL, `type` TEXT NOT NULL, `lastScannedAt` INTEGER, `accessState` TEXT NOT NULL)""",
    """CREATE UNIQUE INDEX IF NOT EXISTS `index_source_treeUri` ON `source` (`treeUri`)""",
    """CREATE TABLE IF NOT EXISTS `category` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `key` TEXT NOT NULL, `customName` TEXT, `color` INTEGER NOT NULL, `isCustom` INTEGER NOT NULL)""",
    """CREATE UNIQUE INDEX IF NOT EXISTS `index_category_key` ON `category` (`key`)""",
    """CREATE TABLE IF NOT EXISTS `screenshot` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uri` TEXT NOT NULL, `sourceId` INTEGER, `displayName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `fileSize` INTEGER NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `dateAdded` INTEGER NOT NULL, `dateModified` INTEGER NOT NULL, `indexedAt` INTEGER, `extractedText` TEXT NOT NULL, `categoryId` INTEGER, `categoryIsManual` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL, `ocrStatus` TEXT NOT NULL, `ocrError` TEXT, `contentHash` TEXT, FOREIGN KEY(`sourceId`) REFERENCES `source`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , FOREIGN KEY(`categoryId`) REFERENCES `category`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )""",
    """CREATE UNIQUE INDEX IF NOT EXISTS `index_screenshot_uri` ON `screenshot` (`uri`)""",
    """CREATE INDEX IF NOT EXISTS `index_screenshot_sourceId` ON `screenshot` (`sourceId`)""",
    """CREATE INDEX IF NOT EXISTS `index_screenshot_categoryId` ON `screenshot` (`categoryId`)""",
    """CREATE INDEX IF NOT EXISTS `index_screenshot_contentHash` ON `screenshot` (`contentHash`)""",
    """CREATE INDEX IF NOT EXISTS `index_screenshot_dateModified` ON `screenshot` (`dateModified`)""",
    """CREATE INDEX IF NOT EXISTS `index_screenshot_isFavorite` ON `screenshot` (`isFavorite`)""",
    """CREATE INDEX IF NOT EXISTS `index_screenshot_ocrStatus` ON `screenshot` (`ocrStatus`)""",
    """CREATE TABLE IF NOT EXISTS `search_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `query` TEXT NOT NULL, `searchedAt` INTEGER NOT NULL)""",
    """CREATE UNIQUE INDEX IF NOT EXISTS `index_search_history_query` ON `search_history` (`query`)""",
    """CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)""",
    """INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '4492b348a544d17e8e7e5d898269b92c')""",
)

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @Test
    fun version1RowsSurviveAndSchemaValidates() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase("migration-test.db")
        val file = context.getDatabasePath("migration-test.db").apply { parentFile?.mkdirs() }

        BundledSQLiteDriver().open(file.path).apply {
            VERSION_1.forEach { execSQL(it) }
            execSQL(
                "INSERT INTO screenshot (uri, displayName, mimeType, fileSize, width, height, dateAdded, " +
                    "dateModified, extractedText, categoryIsManual, isFavorite, ocrStatus) VALUES " +
                    "('content://old/1', 'old.png', 'image/png', 5, 1, 1, 7, 7, '', 0, 1, 'PENDING')",
            )
            execSQL("PRAGMA user_version = 1")
            close()
        }

        // Room validates the migrated tables against the current entities on first use.
        val database = Room.databaseBuilder<VaultDatabase>(context, "migration-test.db")
            .setDriver(BundledSQLiteDriver())
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
            .build()
        val row = database.screenshotDao().observeAll(favoritesOnly = false, newestFirst = true).first().single()
        assertEquals("content://old/1", row.uri)
        assertEquals(true, row.isFavorite)
        assertEquals("REFERENCE", row.storageType)
        database.close()
        context.deleteDatabase("migration-test.db")
        Unit
    }
}
