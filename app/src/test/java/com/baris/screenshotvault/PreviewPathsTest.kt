package com.baris.screenshotvault

import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.importing.ImportProcessor
import com.baris.screenshotvault.data.importing.isPreviewFolder
import com.baris.screenshotvault.data.importing.isPreviewUri
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val TREE = "content://com.android.externalstorage.documents/tree/primary%3ADCIM/document/primary%3ADCIM%2F"
private const val PREVIEW = "${TREE}.thumbnails%2F1000.jpg"
private const val REAL = "${TREE}.private%2Fholiday.jpg"

class PreviewPathsTest {
    @Test
    fun previewAndCacheFoldersAreRecognised() {
        listOf(".thumbnails", "DCIM/.thumbnails", "Pictures/.Thumbnails/sub", "MIUI/Gallery/.cache", "Android/data/com.x/cache/a")
            .forEach { assertTrue(it, isPreviewFolder(it)) }
        assertTrue(isPreviewUri(PREVIEW))
    }

    @Test
    fun otherHiddenAndSimilarlyNamedFoldersAreKept() {
        listOf("", ".private", ".WhatsApp/Images", "thumbnails", "Pictures/cache", "Android/data/com.x/files")
            .forEach { assertFalse(it, isPreviewFolder(it)) }
        assertFalse(isPreviewUri(REAL))
        // Only a folder counts, not the name of the file itself.
        assertFalse(isPreviewUri("${TREE}.thumbnails"))
        assertFalse(isPreviewUri("content://media/picker/0/1000"))
        assertFalse(isPreviewUri("file:///data/user/0/app/files/imports/a.jpg"))
    }

    private val dao = FakeDao()
    private val store = FakeStore()
    private val queue = FakeImportDao(dao)
    private val repository = DefaultScreenshotRepository(dao, store, FakeScheduler())
    private val processor = ImportProcessor(queue, store, repository, HeavyWorkGate(queue))

    @Test
    fun aPreviewQueuedEarlierIsNotImported() = runTest {
        processor.enqueue(listOf(PREVIEW, REAL), null, false)
        processor.prepare()
        processor.run(10)
        assertEquals(listOf(REAL), dao.rows.value.map { it.uri })
    }

    @Test
    fun onlyUntouchedPreviewRecordsAreRemoved() = runTest {
        repository.importImage(PREVIEW)
        repository.importImage(REAL)
        repository.importImage("${TREE}.thumbnails%2Fliked.jpg")
        repository.setFavorite(dao.rows.value.last().id, true)

        repository.removePreviewImports()

        assertEquals(setOf(REAL, "${TREE}.thumbnails%2Fliked.jpg"), dao.rows.value.map { it.uri }.toSet())
    }
}
