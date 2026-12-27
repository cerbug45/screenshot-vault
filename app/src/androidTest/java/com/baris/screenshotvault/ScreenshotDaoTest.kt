package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.core.database.VaultDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScreenshotDaoTest {
    private lateinit var database: VaultDatabase

    @Before
    fun open() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder<VaultDatabase>(context)
            .setDriver(BundledSQLiteDriver())
            .build()
    }

    @After
    fun close() = database.close()

    @Test
    fun countsMatchInsertedRows() = runBlocking {
        val dao = database.screenshotDao()
        assertEquals(0, dao.observeCount().first())
        assertEquals(0, dao.observeFavoriteCount().first())

        dao.insert(screenshot("content://test/1", favorite = false))
        dao.insert(screenshot("content://test/2", favorite = true))
        dao.insert(screenshot("content://test/3", favorite = false))

        assertEquals(3, dao.observeCount().first())
        assertEquals(1, dao.observeFavoriteCount().first())
    }

    @Test
    fun sortsFiltersFavoritesAndDeletes() = runBlocking {
        val dao = database.screenshotDao()
        val old = dao.insert(screenshot("content://test/old", favorite = false).copy(dateAdded = 1))
        val new = dao.insert(screenshot("content://test/new", favorite = false).copy(dateAdded = 2))

        assertEquals(listOf(new, old), dao.observeAll(false, newestFirst = true).first().map { it.id })
        assertEquals(listOf(old, new), dao.observeAll(false, newestFirst = false).first().map { it.id })

        assertEquals(listOf(new), dao.observeRecent(1).first().map { it.id })
        assertEquals(listOf(new, old), dao.observeRecent(5).first().map { it.id })

        dao.setFavorite(old, true)
        assertEquals(listOf(old), dao.observeAll(true, newestFirst = true).first().map { it.id })

        dao.deleteById(old)
        assertEquals(listOf(new), dao.observeAll(false, newestFirst = true).first().map { it.id })
    }

    @Test
    fun recordsSurviveReopeningTheDatabase() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase("persist-test.db")
        fun reopen() = Room.databaseBuilder<VaultDatabase>(context, "persist-test.db")
            .setDriver(BundledSQLiteDriver()).build()
        reopen().apply { screenshotDao().insert(screenshot("content://test/1", favorite = true)); close() }
        reopen().apply {
            assertEquals(1, screenshotDao().observeFavoriteCount().first())
            close()
        }
        context.deleteDatabase("persist-test.db")
        Unit
    }

    private fun screenshot(uri: String, favorite: Boolean) = ScreenshotEntity(
        uri = uri, sourceId = null, displayName = "test.png", mimeType = "image/png",
        fileSize = 1, width = 1, height = 1, dateAdded = 0, dateModified = 0, indexedAt = null,
        extractedText = "", categoryId = null, categoryIsManual = false, isFavorite = favorite,
        ocrStatus = "PENDING", ocrError = null, contentHash = null,
    )
}
