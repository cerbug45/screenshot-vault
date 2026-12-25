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

    private fun screenshot(uri: String, favorite: Boolean) = ScreenshotEntity(
        uri = uri, sourceId = null, displayName = "test.png", mimeType = "image/png",
        fileSize = 1, width = 1, height = 1, dateAdded = 0, dateModified = 0, indexedAt = null,
        extractedText = "", categoryId = null, categoryIsManual = false, isFavorite = favorite,
        ocrStatus = "PENDING", ocrError = null, contentHash = null,
    )
}
