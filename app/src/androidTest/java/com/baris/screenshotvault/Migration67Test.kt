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
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The library of version 6 opens in version 8 with nothing lost. Room itself compares the tables with its schema. */
@RunWith(AndroidJUnit4::class)
class Migration67Test {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun keepsEverythingAndAddsEmptyTables() = runBlocking {
        val name = "migration67.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).also { it.parentFile?.mkdirs() }
        BundledSQLiteDriver().open(file.path).use { connection ->
            VERSION_3.forEach { connection.execSQL(it) }
            listOf(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).forEach { it.migrate(connection) }
            connection.execSQL("INSERT INTO category (id, `key`, color, isCustom) VALUES (3, 'travel', 0, 0)")
            connection.execSQL(
                "INSERT INTO screenshot (id, uri, displayName, mimeType, fileSize, width, height, dateAdded, " +
                    "dateModified, extractedText, categoryId, categoryIsManual, isFavorite, ocrStatus) " +
                    "VALUES (5, 'content://a/5', 'a.png', 'image/png', 1, 1, 1, 1, 1, 'Kedi', 3, 1, 1, 'COMPLETED')",
            )
            connection.execSQL("INSERT INTO tag (id, customName, kind) VALUES (1, 'tatil', 'TOPIC')")
            connection.execSQL("INSERT INTO screenshot_tag (screenshotId, tagId, source) VALUES (5, 1, 'USER')")
            connection.execSQL("INSERT INTO visual_analysis (screenshotId, version, attempts, state) VALUES (5, 2, 1, 'DONE')")
            connection.execSQL("PRAGMA user_version = 6")
        }
        val database = Room.databaseBuilder<VaultDatabase>(context, name)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
            .build()
        try {
            val row = database.screenshotDao().findById(5)!!
            assertEquals("Kedi", row.extractedText)
            assertEquals(true, row.isFavorite && row.categoryIsManual)
            assertEquals("tatil", database.screenshotDao().imageTags(5).single().customName)
            val visual = database.insightDao().observeVisual(5).first()!!
            assertEquals("DONE", visual.state)
            assertNull(visual.labels)
        } finally {
            database.close()
        }
        BundledSQLiteDriver().open(file.path).use { connection ->
            NEW_TABLES.forEach { table ->
                connection.prepare("SELECT COUNT(*) FROM `$table`").use {
                    it.step()
                    assertEquals(table, 0L, it.getLong(0))
                }
            }
        }
        context.deleteDatabase(name)
        Unit
    }

    private companion object {
        val NEW_TABLES = listOf(
            "image_print", "document", "sensitive_finding", "smart_album", "relation", "product", "price_entry", "trip",
            "trip_item", "reminder", "dismissal", "vault_item", "cloud_copy", "cloud_task",
        )
    }
}
