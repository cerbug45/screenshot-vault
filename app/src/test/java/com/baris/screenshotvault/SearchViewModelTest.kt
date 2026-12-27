package com.baris.screenshotvault

import androidx.lifecycle.SavedStateHandle
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.ocr.OcrProcessor
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.feature.search.SearchState
import com.baris.screenshotvault.feature.search.SearchViewModel
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val dao = FakeDao()
    private val engine = FakeEngine()
    private val repository = DefaultScreenshotRepository(dao, FakeStore(), FakeScheduler()).apply {
        // Stays on the test's own clock.
        searchContext = EmptyCoroutineContext
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun idleThenResultsThenNoResultsThenCleared() = runTest(dispatcher) {
        engine.texts["content://a/1"] = "Boarding pass"
        repository.importImage("content://a/1")
        OcrProcessor(dao, engine, HeavyWorkGate(FakeImportDao(dao))).run(10)
        val model = SearchViewModel(repository, SavedStateHandle())
        model.state.launchIn(backgroundScope)
        advanceUntilIdle()
        assertEquals(SearchState.Idle, model.state.value)

        model.setQuery("board")
        advanceUntilIdle()
        assertEquals("content://a/1", (model.state.value as SearchState.Results).items.single().uri)

        model.setQuery("zzz")
        advanceUntilIdle()
        assertEquals(SearchState.NoResults, model.state.value)

        model.setQuery("!!!")
        advanceUntilIdle()
        assertEquals(SearchState.NoResults, model.state.value)

        model.setQuery("")
        advanceUntilIdle()
        assertEquals(SearchState.Idle, model.state.value)
    }

    @Test
    fun suggestsOnlyCategoriesThatWouldFindSomething() = runTest(dispatcher) {
        repeat(3) { repository.importImage("content://a/$it") }
        repository.setCategory(1, CatalogCategory.FOOD)
        repository.setCategory(2, CatalogCategory.TRAVEL)
        repository.setCategory(3, CatalogCategory.TRAVEL)
        val model = SearchViewModel(repository, SavedStateHandle())
        model.suggestions.launchIn(backgroundScope)
        advanceUntilIdle()
        assertEquals(listOf(CatalogCategory.TRAVEL, CatalogCategory.FOOD), model.suggestions.value)
    }

    @Test
    fun openResultsFollowTheLibraryButNotEveryStep() = runTest(dispatcher) {
        val model = SearchViewModel(repository, SavedStateHandle())
        val seen = mutableListOf<Int>()
        model.state.onEach { if (it is SearchState.Results) seen += it.items.size }.launchIn(backgroundScope)
        model.setQuery("board")
        advanceUntilIdle()
        assertEquals(SearchState.NoResults, model.state.value)

        val processor = OcrProcessor(dao, engine, HeavyWorkGate(FakeImportDao(dao)))
        repeat(20) {
            engine.texts["content://a/$it"] = "Boarding pass"
            repository.importImage("content://a/$it")
            processor.run(1)
            advanceTimeBy(50)
        }
        advanceUntilIdle()

        assertEquals(20, (model.state.value as SearchState.Results).items.size)
        assertTrue("20 images in one second gave $seen", seen.size <= 5)
    }
}
