package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.SQLiteConnection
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
import com.baris.screenshotvault.domain.model.ContentFormat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Migration45Test {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun oldDataSurvivesAndNewColumnsHaveDefaults() = runBlocking {
        val name = "migration45-data.db"
        createVersion4(name)
        val database = open(name)
        try {
            val dao = database.screenshotDao()
            val manual = dao.findById(5)!!
            assertEquals(true, manual.isFavorite)
            assertEquals(9L, manual.categoryId)
            assertEquals(true, manual.categoryIsManual)
            assertEquals("Kedi", manual.extractedText)
            assertEquals(7L, manual.sourceId)
            val automatic = dao.findById(6)!!
            assertEquals(1L, automatic.categoryId)
            assertEquals(false, automatic.categoryIsManual)
            listOf(manual, automatic).forEach {
                assertNull(it.subcategoryId)
                assertNull(it.categoryConfidence)
                assertEquals(0, it.classifierVersion)
                assertEquals(ContentFormat.UNKNOWN, it.contentFormat)
            }
            assertEquals(5L, dao.search("\"kedi\"", 10).first().single().id)
            assertEquals(1, database.importDao().openCount())

            dao.setAutomaticCategory(5, 2)
            assertEquals(9L, dao.findById(5)!!.categoryId)
            // The gallery query lists its columns by hand.
            assertEquals(2, dao.observeAll(favoritesOnly = false, newestFirst = true).first().size)
        } finally {
            database.close()
        }
        BundledSQLiteDriver().open(context.getDatabasePath(name).path).use { connection ->
            assertEquals(1L, connection.count("search_history"))
            assertEquals(1L, connection.count("import_batch"))
            assertEquals(1L, connection.count("import_item"))
            assertEquals(2L, connection.count("category"))
        }
        context.deleteDatabase(name)
        Unit
    }

    @Test
    fun tagTablesHaveKeysIndicesAndCascades() = runBlocking {
        val name = "migration45-tags.db"
        createVersion4(name)
        open(name).also { it.screenshotDao().findById(5) }.close()
        BundledSQLiteDriver().open(context.getDatabasePath(name).path).use { connection ->
            connection.execSQL("PRAGMA foreign_keys = ON")
            assertEquals(
                setOf("screenshot", "tag"),
                connection.strings("SELECT \"table\" FROM pragma_foreign_key_list('screenshot_tag')").toSet(),
            )
            assertTrue("index_screenshot_tag_tagId" in connection.strings("SELECT name FROM pragma_index_list('screenshot_tag')"))
            assertTrue("index_tag_key" in connection.strings("SELECT name FROM pragma_index_list('tag')"))

            connection.execSQL("INSERT INTO tag (id, `key`, kind) VALUES (1, 'qr_code', 'ATTRIBUTE')")
            connection.execSQL("INSERT INTO tag (id, customName, kind) VALUES (2, 'x', 'TOPIC')")
            val link = "INSERT INTO screenshot_tag (screenshotId, tagId, source) VALUES "
            connection.execSQL("$link (5, 1, 'AUTO')")
            connection.execSQL("$link (6, 2, 'USER')")
            assertTrue(runCatching { connection.execSQL("$link (5, 1, 'USER')") }.isFailure)
            assertTrue(runCatching { connection.execSQL("$link (99, 1, 'AUTO')") }.isFailure)

            connection.execSQL("DELETE FROM screenshot WHERE id = 5")
            assertEquals(1L, connection.count("screenshot_tag"))
            connection.execSQL("DELETE FROM tag WHERE id = 2")
            assertEquals(0L, connection.count("screenshot_tag"))
        }
        context.deleteDatabase(name)
        Unit
    }

    private suspend fun createVersion4(name: String) {
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).also { it.parentFile?.mkdirs() }
        BundledSQLiteDriver().open(file.path).use { connection ->
            VERSION_3.forEach { connection.execSQL(it) }
            MIGRATION_3_4.migrate(connection)
            connection.execSQL("INSERT INTO source (id, treeUri, type, accessState) VALUES (7, 'content://t', 'FOLDER', 'OK')")
            connection.execSQL("INSERT INTO category (id, `key`, color, isCustom) VALUES (1, 'shopping', 0, 0), (9, 'other', 0, 0)")
            connection.execSQL(
                "INSERT INTO screenshot (id, uri, sourceId, displayName, mimeType, fileSize, width, height, dateAdded, " +
                    "dateModified, extractedText, categoryId, categoryIsManual, isFavorite, ocrStatus) VALUES " +
                    "(5, 'content://x', 7, 'x', 'image/png', 1, 1, 1, 1, 1, 'Kedi', 9, 1, 1, 'COMPLETED'), " +
                    "(6, 'content://y', NULL, 'y', 'image/png', 1, 1, 1, 2, 2, 'sepet', 1, 0, 0, 'COMPLETED')",
            )
            connection.execSQL("INSERT INTO screenshot_fts (rowid, body) VALUES (5, 'kedi'), (6, 'sepet')")
            connection.execSQL("INSERT INTO search_history (query, searchedAt) VALUES ('kedi', 1)")
            connection.execSQL("INSERT INTO import_batch (id, sourceId, createdAt, state, repairOnly) VALUES (1, 7, 1, 'ACTIVE', 0)")
            connection.execSQL("INSERT INTO import_item (batchId, sourceUri, status, attempts) VALUES (1, 'content://z', 'PENDING', 0)")
            connection.execSQL("PRAGMA user_version = 4")
        }
    }

    private fun open(name: String) = Room.databaseBuilder<VaultDatabase>(context, name)
        .setDriver(BundledSQLiteDriver())
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
        .build()

    private fun SQLiteConnection.strings(sql: String): List<String> = prepare(sql).use { statement ->
        buildList { while (statement.step()) add(statement.getText(0)) }
    }

    private fun SQLiteConnection.count(table: String): Long = prepare("SELECT COUNT(*) FROM $table").use {
        it.step()
        it.getLong(0)
    }
}
