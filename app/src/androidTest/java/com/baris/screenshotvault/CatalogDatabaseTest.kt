package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogDatabaseTest {
    private val database = Room.inMemoryDatabaseBuilder<VaultDatabase>(
        InstrumentationRegistry.getInstrumentation().targetContext,
    ).setDriver(BundledSQLiteDriver()).build()
    private val dao = database.screenshotDao()

    @After
    fun close() = database.close()

    private suspend fun insert(): Long {
        dao.ensureCategories()
        return dao.insert(
            ScreenshotEntity(
                uri = "a", sourceId = null, displayName = "a", mimeType = "image/png", fileSize = 1, width = 1,
                height = 1, dateAdded = 1, dateModified = 1, indexedAt = 1, extractedText = "", categoryId = null,
                categoryIsManual = false, isFavorite = false, ocrStatus = "COMPLETED", ocrError = null,
                contentHash = "a",
            ),
        )
    }

    /** The foreign key on categoryId fails for a category without a row. */
    @Test
    fun everyCatalogCategoryCanBeAssigned() = runBlocking {
        val id = insert()
        dao.ensureCategories()
        CatalogCategory.entries.forEach {
            dao.writeCategory(id, it.id, manual = false)
            assertEquals(it.id, dao.findById(id)!!.categoryId)
        }
    }

    @Test
    fun subcategoryFollowsItsCategory() = runBlocking {
        val id = insert()
        assertFalse(dao.setAutomaticSubcategory(id, Subcategory.TRAVEL_FLIGHT))
        dao.setAutomaticCategory(id, CatalogCategory.TRAVEL.id)
        assertFalse(dao.setAutomaticSubcategory(id, Subcategory.FOOD_RECIPE))
        assertTrue(dao.setAutomaticSubcategory(id, Subcategory.TRAVEL_FLIGHT))
        dao.setAutomaticCategory(id, CatalogCategory.TRAVEL.id)
        assertEquals(Subcategory.TRAVEL_FLIGHT.id, dao.findById(id)!!.subcategoryId)
        dao.setAutomaticCategory(id, CatalogCategory.FOOD.id)
        assertNull(dao.findById(id)!!.subcategoryId)
    }

    @Test
    fun manualChoiceIsNotOverwritten() = runBlocking {
        val id = insert()
        dao.writeCategory(id, CatalogCategory.FINANCE.id, manual = false)
        assertTrue(dao.setManualSubcategory(id, Subcategory.FINANCE_TAX))
        dao.setAutomaticCategory(id, CatalogCategory.FOOD.id)
        assertFalse(dao.setAutomaticSubcategory(id, Subcategory.FINANCE_CARD))
        val row = dao.findById(id)!!
        assertEquals(CatalogCategory.FINANCE.id, row.categoryId)
        assertEquals(Subcategory.FINANCE_TAX.id, row.subcategoryId)
        assertTrue(row.categoryIsManual)

        dao.writeCategory(id, CatalogCategory.HEALTH.id, manual = true)
        assertNull(dao.findById(id)!!.subcategoryId)
    }
}
