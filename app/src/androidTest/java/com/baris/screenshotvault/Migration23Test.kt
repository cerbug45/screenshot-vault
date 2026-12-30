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

/** A Phase 3A (version 2) database, copied from schemas/.../2.json. */
private val VERSION_2 = listOf(
    """CREATE TABLE `source` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `treeUri` TEXT NOT NULL, `type` TEXT NOT NULL, `lastScannedAt` INTEGER, `accessState` TEXT NOT NULL)""",
    """CREATE UNIQUE INDEX `index_source_treeUri` ON `source` (`treeUri`)""",
    """CREATE TABLE `category` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `key` TEXT NOT NULL, `customName` TEXT, `color` INTEGER NOT NULL, `isCustom` INTEGER NOT NULL)""",
    """CREATE UNIQUE INDEX `index_category_key` ON `category` (`key`)""",
    """CREATE TABLE `screenshot` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uri` TEXT NOT NULL, `sourceId` INTEGER, `displayName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `fileSize` INTEGER NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `dateAdded` INTEGER NOT NULL, `dateModified` INTEGER NOT NULL, `indexedAt` INTEGER, `extractedText` TEXT NOT NULL, `categoryId` INTEGER, `categoryIsManual` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL, `ocrStatus` TEXT NOT NULL, `ocrError` TEXT, `contentHash` TEXT, `storageType` TEXT NOT NULL DEFAULT 'REFERENCE', FOREIGN KEY(`sourceId`) REFERENCES `source`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , FOREIGN KEY(`categoryId`) REFERENCES `category`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )""",
    """CREATE UNIQUE INDEX `index_screenshot_uri` ON `screenshot` (`uri`)""",
    """CREATE INDEX `index_screenshot_sourceId` ON `screenshot` (`sourceId`)""",
    """CREATE INDEX `index_screenshot_categoryId` ON `screenshot` (`categoryId`)""",
    """CREATE INDEX `index_screenshot_contentHash` ON `screenshot` (`contentHash`)""",
    """CREATE INDEX `index_screenshot_dateAdded` ON `screenshot` (`dateAdded`)""",
    """CREATE INDEX `index_screenshot_dateModified` ON `screenshot` (`dateModified`)""",
    """CREATE INDEX `index_screenshot_isFavorite` ON `screenshot` (`isFavorite`)""",
    """CREATE INDEX `index_screenshot_ocrStatus` ON `screenshot` (`ocrStatus`)""",
    """CREATE TABLE `search_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `query` TEXT NOT NULL, `searchedAt` INTEGER NOT NULL)""",
    """CREATE UNIQUE INDEX `index_search_history_query` ON `search_history` (`query`)""",
    """CREATE TABLE room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)""",
    """INSERT INTO room_master_table (id,identity_hash) VALUES(42, 'd3e8041a224c61ca48e3edfb338052b9')""",
)

@RunWith(AndroidJUnit4::class)
class Migration23Test {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun phase3aRecordsSurviveAndAreQueuedForReading() = runBlocking {
        context.deleteDatabase(NAME)
        val file = context.getDatabasePath(NAME).apply { parentFile?.mkdirs() }
        BundledSQLiteDriver().open(file.path).apply {
            VERSION_2.forEach { execSQL(it) }
            listOf("('content://old/1', 'one.png', 'image/png', 5, 1, 1, 7, 7, '', 0, 1, 'PENDING', 'h1', 'REFERENCE')",
                "('file:///data/old2.png', 'two.png', 'image/png', 6, 2, 2, 8, 8, '', 0, 0, 'PENDING', 'h2', 'COPY')",
            ).forEach {
                execSQL(
                    "INSERT INTO screenshot (uri, displayName, mimeType, fileSize, width, height, dateAdded, " +
                        "dateModified, extractedText, categoryIsManual, isFavorite, ocrStatus, contentHash, storageType) " +
                        "VALUES $it",
                )
            }
            execSQL("PRAGMA user_version = 2")
            close()
        }

        // Room validates the migrated tables, including the FTS5 table, against the version 3 entities.
        val database = open()
        val dao = database.screenshotDao()
        val rows = dao.observeAll(favoritesOnly = false, newestFirst = false).first()
        assertEquals(listOf("content://old/1", "file:///data/old2.png"), rows.map { it.uri })
        assertEquals(listOf(true, false), rows.map { it.isFavorite })
        assertEquals(listOf("REFERENCE", "COPY"), rows.map { it.storageType })
        assertEquals(listOf("h1", "h2"), rows.map { it.contentHash })
        assertEquals(listOf(7L, 8L), rows.map { it.dateAdded })
        assertEquals(2, dao.unfinishedCount())

        dao.saveText(rows[0].id, "hello", "hello", 1)
        database.close()

        // Status, text and index all persist.
        val reopened = open()
        assertEquals(1, reopened.screenshotDao().unfinishedCount())
        val hit = reopened.screenshotDao().search("\"hello\"", 10).first().single()
        assertEquals("COMPLETED", hit.ocrStatus)
        assertEquals("hello", hit.extractedText)
        reopened.close()
        context.deleteDatabase(NAME)
        Unit
    }

    private fun open() = Room.databaseBuilder<VaultDatabase>(context, NAME)
        .setDriver(BundledSQLiteDriver())
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
        .build()

    private companion object {
        const val NAME = "migration23-test.db"
    }
}
