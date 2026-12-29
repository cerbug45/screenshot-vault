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

/** Version 3, copied from schemas/.../3.json. */
internal val VERSION_3 = listOf(
    """CREATE TABLE IF NOT EXISTS `source` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `treeUri` TEXT NOT NULL, `type` TEXT NOT NULL, `lastScannedAt` INTEGER, `accessState` TEXT NOT NULL)""",
    """CREATE UNIQUE INDEX IF NOT EXISTS `index_source_treeUri` ON `source` (`treeUri`)""",
    """CREATE TABLE IF NOT EXISTS `category` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `key` TEXT NOT NULL, `customName` TEXT, `color` INTEGER NOT NULL, `isCustom` INTEGER NOT NULL)""",
    """CREATE UNIQUE INDEX IF NOT EXISTS `index_category_key` ON `category` (`key`)""",
    """CREATE TABLE IF NOT EXISTS `screenshot` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uri` TEXT NOT NULL, `sourceId` INTEGER, `displayName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `fileSize` INTEGER NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `dateAdded` INTEGER NOT NULL, `dateModified` INTEGER NOT NULL, `indexedAt` INTEGER, `extractedText` TEXT NOT NULL, `categoryId` INTEGER, `categoryIsManual` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL, `ocrStatus` TEXT NOT NULL, `ocrError` TEXT, `contentHash` TEXT, `storageType` TEXT NOT NULL DEFAULT 'REFERENCE', `ocrAttempts` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`sourceId`) REFERENCES `source`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , FOREIGN KEY(`categoryId`) REFERENCES `category`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )""",
    """CREATE UNIQUE INDEX IF NOT EXISTS `index_screenshot_uri` ON `screenshot` (`uri`)""",
    """CREATE INDEX IF NOT EXISTS `index_screenshot_sourceId` ON `screenshot` (`sourceId`)""",
    """CREATE INDEX IF NOT EXISTS `index_screenshot_categoryId` ON `screenshot` (`categoryId`)""",
    """CREATE INDEX IF NOT EXISTS `index_screenshot_contentHash` ON `screenshot` (`contentHash`)""",
    """CREATE INDEX IF NOT EXISTS `index_screenshot_dateAdded` ON `screenshot` (`dateAdded`)""",
    """CREATE INDEX IF NOT EXISTS `index_screenshot_dateModified` ON `screenshot` (`dateModified`)""",
    """CREATE INDEX IF NOT EXISTS `index_screenshot_isFavorite` ON `screenshot` (`isFavorite`)""",
    """CREATE INDEX IF NOT EXISTS `index_screenshot_ocrStatus` ON `screenshot` (`ocrStatus`)""",
    """CREATE TABLE IF NOT EXISTS `search_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `query` TEXT NOT NULL, `searchedAt` INTEGER NOT NULL)""",
    """CREATE UNIQUE INDEX IF NOT EXISTS `index_search_history_query` ON `search_history` (`query`)""",
    """CREATE VIRTUAL TABLE IF NOT EXISTS `screenshot_fts` USING FTS5(`body`, tokenize=`ascii`)""",
    """CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)""",
    """INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '7f9b9bbe0ab55ebf3cef46c802fe8faf')""",
)

@RunWith(AndroidJUnit4::class)
class Migration34Test {
    @Test
    fun recordsIndexAndFolderLinksSurvive() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration34.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).also { it.parentFile?.mkdirs() }
        BundledSQLiteDriver().open(file.path).let { connection ->
            VERSION_3.forEach { connection.execSQL(it) }
            connection.execSQL("INSERT INTO source (id, treeUri, type, accessState) VALUES (7, 'content://t', 'FOLDER', 'OK')")
            connection.execSQL(
                "INSERT INTO screenshot (id, uri, sourceId, displayName, mimeType, fileSize, width, height, dateAdded, " +
                    "dateModified, extractedText, categoryIsManual, isFavorite, ocrStatus, storageType, ocrAttempts) " +
                    "VALUES (5, 'content://x', 7, 'x', 'image/png', 1, 1, 1, 1, 1, 'kedi', 0, 1, 'COMPLETED', 'REFERENCE', 1)",
            )
            connection.execSQL("INSERT INTO screenshot_fts (rowid, body) VALUES (5, 'kedi')")
            connection.execSQL("PRAGMA user_version = 3")
            connection.close()
        }

        // Opening validates the migrated schema against the entities.
        val database = Room.databaseBuilder<VaultDatabase>(context, name)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
            .build()
        try {
            val found = database.screenshotDao().search("\"kedi\"", 10).first().single()
            assertEquals(5L, found.id)
            assertEquals(7L, found.sourceId)
            assertEquals(true, found.isFavorite)
            assertEquals(0, database.importDao().openCount())
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }
}
