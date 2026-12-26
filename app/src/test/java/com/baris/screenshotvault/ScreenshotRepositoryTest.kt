package com.baris.screenshotvault

import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.domain.model.ImportError
import com.baris.screenshotvault.domain.model.ImportResult
import com.baris.screenshotvault.domain.model.SortOrder
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenshotRepositoryTest {
    private val dao = FakeDao()
    private val store = FakeStore()
    private val repository = DefaultScreenshotRepository(dao, store, FakeScheduler())

    private suspend fun all() = repository.observe(false, SortOrder.NEWEST).first()

    @Test
    fun sameImageIsImportedOnceEvenInParallel() = runTest {
        val results = List(5) { async { repository.importImage("content://a/1") } }.awaitAll()
        assertEquals(1, results.count { it == ImportResult.Imported })
        assertEquals(4, results.count { it == ImportResult.Duplicate })
        assertEquals(1, all().size)
    }

    @Test
    fun sameBytesUnderAnotherUriIsADuplicate() = runTest {
        store.hashes["content://a/1"] = "h"
        store.hashes["content://b/2"] = "h"
        repository.importImage("content://a/1")
        assertEquals(ImportResult.Duplicate, repository.importImage("content://b/2"))
        assertEquals("content://a/1", all().single().uri)
    }

    @Test
    fun reimportRepairsARecordWhoseAccessWasLostAndKeepsFavorite() = runTest {
        store.hashes["content://a/1"] = "h"
        store.hashes["content://b/2"] = "h"
        repository.importImage("content://a/1")
        repository.setFavorite(all().single().id, true)
        store.broken += "content://a/1"

        repository.importImage("content://b/2")

        val row = all().single()
        assertEquals("content://b/2", row.uri)
        assertTrue(row.isFavorite)
        assertEquals(listOf("content://a/1"), store.discarded)
    }

    @Test
    fun errorsAreReportedAndNothingIsStored() = runTest {
        store.errors["content://a/1"] = ImportError.INACCESSIBLE
        assertEquals(
            ImportResult.Failed(ImportError.INACCESSIBLE, "content://a/1"),
            repository.importImage("content://a/1"),
        )
        assertTrue(all().isEmpty())
    }

    @Test
    fun failedInsertReleasesTheStoredImage() = runTest {
        dao.failInsert = true
        assertEquals(ImportResult.Failed(ImportError.UNKNOWN, null), repository.importImage("content://a/1"))
        assertEquals(listOf("content://a/1"), store.discarded)
    }

    @Test
    fun favoriteCanBeSetRemovedAndFiltered() = runTest {
        repository.importImage("content://a/1")
        repository.importImage("content://a/2")
        val id = all().first().id
        repository.setFavorite(id, true)
        assertEquals(listOf(id), repository.observe(true, SortOrder.NEWEST).first().map { it.id })
        repository.setFavorite(id, false)
        assertTrue(repository.observe(true, SortOrder.NEWEST).first().isEmpty())
    }

    @Test
    fun deleteRemovesTheRecordAndReleasesItOnce() = runTest {
        repository.importImage("content://a/1")
        val id = all().single().id
        repository.delete(id)
        repository.delete(id)
        assertTrue(all().isEmpty())
        assertEquals(listOf("content://a/1"), store.discarded)
    }
}
