package com.baris.screenshotvault

import androidx.lifecycle.SavedStateHandle
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.importing.FolderSources
import com.baris.screenshotvault.data.importing.ImportManager
import com.baris.screenshotvault.data.importing.ImportProcessor
import com.baris.screenshotvault.data.importing.ImportState
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ImportError
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.feature.gallery.GalleryViewModel
import com.baris.screenshotvault.feature.gallery.GridState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GalleryViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val dao = FakeDao()
    private val store = FakeStore()
    private val repository = DefaultScreenshotRepository(dao, store, FakeScheduler())

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val queue = FakeImportDao(dao)
    private val processor = ImportProcessor(queue, store, repository, HeavyWorkGate(queue))

    private fun manager(): ImportManager {
        val scope = CoroutineScope(dispatcher)
        return ImportManager(
            repository, queue, processor, FakeImportScheduler(scope, processor),
            FolderSources(queue, FakeFolderAccess()), FakeScheduler(), scope,
        )
    }

    private fun TestScope.viewModel(saved: SavedStateHandle = SavedStateHandle(), manager: ImportManager = manager()) =
        GalleryViewModel(repository, manager, saved).also {
            it.grid.launchIn(backgroundScope)
            it.categories.launchIn(backgroundScope)
        }

    private fun GalleryViewModel.ids() = (grid.value as GridState.Content).items.map { it.id }

    @Test
    fun importReportsSuccessDuplicatesAndFailures() = runTest(dispatcher) {
        store.errors["content://a/bad"] = ImportError.CORRUPT
        val model = viewModel()
        model.import(listOf("content://a/1", "content://a/1", "content://a/bad"))
        advanceUntilIdle()

        val finished = model.importState.value as ImportState.Finished
        assertEquals(1, finished.imported)
        assertEquals(1, finished.duplicates)
        assertEquals(ImportError.CORRUPT, finished.failures.single().error)
        assertEquals(1, model.ids().size)
        model.dismissImport()
        assertEquals(ImportState.Idle, model.importState.value)
    }

    @Test
    fun cancellingThePickerChangesNothing() = runTest(dispatcher) {
        val model = viewModel()
        model.import(emptyList())
        assertEquals(ImportState.Idle, model.importState.value)
    }

    @Test
    fun queuedImagesAreImportedAfterARestart() = runTest(dispatcher) {
        processor.enqueue(listOf("content://a/1"), null, false)
        val model = viewModel()
        advanceUntilIdle()
        assertEquals(1, (model.importState.value as ImportState.Finished).imported)
    }

    @Test
    fun sortAndFilterApplyAndAreRestored() = runTest(dispatcher) {
        val saved = SavedStateHandle()
        val model = viewModel(saved)
        model.import(listOf("content://a/1", "content://a/2"))
        advanceUntilIdle()
        assertEquals(listOf(2L, 1L), model.ids())

        model.toggleSort()
        advanceUntilIdle()
        assertEquals(listOf(1L, 2L), model.ids())

        repository.setFavorite(2, true)
        model.showFavoritesOnly(true)
        advanceUntilIdle()
        assertEquals(listOf(2L), model.ids())

        repository.setCategory(1, CatalogCategory.TRAVEL)
        advanceUntilIdle()
        assertEquals(listOf(CatalogCategory.TRAVEL), model.categories.value)
        model.showCategory(CatalogCategory.TRAVEL)
        advanceUntilIdle()
        assertEquals(emptyList<Long>(), model.ids())
        model.showAll()
        advanceUntilIdle()
        assertEquals(listOf(1L, 2L), model.ids())
        model.showFavoritesOnly(true)

        val restored = viewModel(saved)
        advanceUntilIdle()
        assertEquals(true, restored.options.value.favoritesOnly)
        assertEquals(SortOrder.OLDEST, restored.options.value.sort)
    }
}
