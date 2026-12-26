package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.BuiltInCategories
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.domain.model.CatalogCategory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val NAME = "built-in-categories.db"

@RunWith(AndroidJUnit4::class)
class BuiltInCategoriesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    @After
    fun clean() {
        context.deleteDatabase(NAME)
    }

    /** Opens the database with the callback by running a query that writes no category. */
    private suspend fun open() {
        val database = Room.databaseBuilder<VaultDatabase>(context, NAME)
            .setDriver(BundledSQLiteDriver()).addCallback(BuiltInCategories).build()
        database.screenshotDao().allUris()
        database.close()
    }

    private fun rows(): List<String> = BundledSQLiteDriver().open(context.getDatabasePath(NAME).path).use { connection ->
        connection.prepare("SELECT id, `key`, color FROM category ORDER BY id").use {
            buildList { while (it.step()) add("${it.getLong(0)}:${it.getText(1)}:${it.getLong(2)}") }
        }
    }

    private val builtIn = CatalogCategory.entries.sortedBy { it.id }.map { "${it.id}:${it.key}:0" }

    @Test
    fun aNewDatabaseHasAllOfThemOnce() = runBlocking {
        open()
        open()
        assertEquals(builtIn, rows())
    }

    @Test
    fun existingRowsAreKeptAndMissingOnesAdded() = runBlocking {
        open()
        BundledSQLiteDriver().open(context.getDatabasePath(NAME).path).use {
            it.execSQL("DELETE FROM category WHERE id >= 10")
            it.execSQL("UPDATE category SET color = 5 WHERE id = 1")
            it.execSQL("INSERT INTO category (id, `key`, customName, color, isCustom) VALUES (1000, 'custom_x', 'x', 7, 1)")
        }
        open()
        assertEquals(listOf("1:shopping:5") + builtIn.drop(1) + "1000:custom_x:7", rows())
    }
}
