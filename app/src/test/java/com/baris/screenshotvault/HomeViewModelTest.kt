package com.baris.screenshotvault

import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.importing.FolderSources
import com.baris.screenshotvault.data.importing.ImportManager
import com.baris.screenshotvault.data.importing.ImportProcessor
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.data.repository.RoomLibraryRepository
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.feature.home.HomeViewModel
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
class HomeViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val dao = FakeDao()
    private val store = FakeStore()
    private val repository = DefaultScreenshotRepository(dao, store, FakeScheduler())
    private val queue = FakeImportDao(dao)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): HomeViewModel {
        val scope = CoroutineScope(dispatcher)
        val processor = ImportProcessor(queue, store, repository, HeavyWorkGate(queue))
        val imports = ImportManager(
            repository, queue, processor, FakeImportScheduler(scope, processor),
            FolderSources(queue, FakeFolderAccess()), FakeScheduler(), scope,
        )
        return HomeViewModel(RoomLibraryRepository(dao), repository, imports, FakeAnalysisSettings()).also { it.state.launchIn(backgroundScope) }
    }

    @Test
    fun anEmptyLibraryIsKnownToBeEmpty() = runTest(dispatcher) {
        val state = checkNotNull(viewModel().state.value)
        assertEquals(0, state.stats.total)
        assertEquals(emptyList<Any>(), state.recent + state.categories)
    }

    @Test
    fun showsTheNewestAndTheFullestCategories() = runTest(dispatcher) {
        repeat(15) { repository.importImage("content://a/$it") }
        listOf(
            CatalogCategory.FOOD to 1..1, CatalogCategory.TRAVEL to 2..4, CatalogCategory.HEALTH to 5..6,
            CatalogCategory.NATURE to 7..7, CatalogCategory.FINANCE to 8..8,
        ).forEach { (category, ids) -> ids.forEach { repository.setCategory(it.toLong(), category) } }
        val model = viewModel()
        advanceUntilIdle()

        val state = checkNotNull(model.state.value)
        assertEquals(15, state.stats.total)
        assertEquals((15L downTo 4L).toList(), state.recent.map { it.id })
        // Among equals the catalog's own order decides, so the tiles do not swap places.
        assertEquals(
            listOf(
                CatalogCategory.TRAVEL to 3, CatalogCategory.HEALTH to 2, CatalogCategory.FOOD to 1,
                CatalogCategory.FINANCE to 1,
            ),
            state.categories,
        )
    }

    @Test
    fun picksFromHomeAreImported() = runTest(dispatcher) {
        val model = viewModel()
        model.imports.import(listOf("content://a/1"))
        advanceUntilIdle()
        assertEquals(1, model.state.value?.stats?.total)
    }
}
