package com.baris.screenshotvault.feature.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.data.insight.SearchHistory
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.OcrProgress
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.SearchFilters
import com.baris.screenshotvault.domain.model.SearchHit
import com.baris.screenshotvault.domain.model.SearchSort
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SearchState {
    /** Nothing typed yet. */
    data object Idle : SearchState
    data object Loading : SearchState
    data object Error : SearchState
    data object NoResults : SearchState
    data class Results(val hits: List<SearchHit>, val total: Int, val corrected: String? = null) : SearchState {
        val items: List<Screenshot> get() = hits.map { it.screenshot }
        val hasMore: Boolean get() = total > hits.size
    }
}

private const val PAGE_SIZE = 60
private const val TYPING_PAUSE_MS = 250L
private const val SUGGESTIONS = 6

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: ScreenshotRepository,
    private val saved: SavedStateHandle,
    private val history: SearchHistory = SearchHistory.None,
) : ViewModel() {
    val query: StateFlow<String> = saved.getStateFlow("query", "")

    private val limit = MutableStateFlow(PAGE_SIZE)
    private val attempt = MutableStateFlow(0)

    private val sort = saved.getStateFlow("sort", SearchSort.RELEVANCE.name)
    private val period = saved.getStateFlow<String?>("period", null)
    private val category = saved.getStateFlow<String?>("category", null)
    private val format = saved.getStateFlow<String?>("format", null)
    private val favorites = saved.getStateFlow("favorites", false)

    val choices: StateFlow<SearchChoices> = combine(sort, period, category, format, favorites) { _, _, _, _, _ -> readChoices() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, readChoices())

    private fun readChoices() = SearchChoices(
        SearchSort.entries.first { it.name == sort.value },
        SearchPeriod.entries.firstOrNull { it.name == period.value },
        CatalogCategory.fromKey(category.value),
        ContentFormat.entries.firstOrNull { it.key == format.value },
        favorites.value,
    )

    fun choose(choices: SearchChoices) {
        limit.value = PAGE_SIZE
        saved["sort"] = choices.sort.name
        saved["period"] = choices.period?.name
        saved["category"] = choices.category?.key
        saved["format"] = choices.format?.key
        saved["favorites"] = choices.favoritesOnly
    }

    val asGrid: StateFlow<Boolean> = saved.getStateFlow("asGrid", false)

    fun showAsGrid(value: Boolean) { saved["asGrid"] = value }

    /** What the user has searched for, latest first. */
    val recent: StateFlow<List<String>> = history.observe()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Called when a search has led somewhere, so that half-typed words are not kept. */
    fun remember() = write { history.remember(query.value.trim()) }

    fun forget(search: String) = write { history.forget(search) }

    fun forgetAll() = write { history.clear() }

    private fun write(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The history is a convenience; without it searching goes on.
            }
        }
    }

    val state: StateFlow<SearchState> = combine(query, choices, attempt) { text, choices, _ -> text to choices }
        .flatMapLatest { (text, choices) ->
            val filters = choices.toFilters()
            if (text.isBlank() && !filters.choose) flow { emit(SearchState.Idle) } else results(text, filters)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchState.Idle)

    val progress: StateFlow<OcrProgress?> = repository.observeOcrProgress()
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** What to offer before anything is typed: the fullest categories, whose names search understands. */
    val suggestions: StateFlow<List<CatalogCategory>> = repository.observeCategoryCounts()
        .map { counts ->
            CatalogCategory.sorted.filter { (counts[it] ?: 0) > 0 }.sortedByDescending { counts[it] }.take(SUGGESTIONS)
        }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun SearchChoices.toFilters() =
        SearchFilters(category, format, favoritesOnly, period?.of?.invoke(LocalDate.now()), sort = sort)

    private fun results(text: String, filters: SearchFilters): Flow<SearchState> = flow {
        emit(SearchState.Loading)
        delay(TYPING_PAUSE_MS)
        // Growing the page keeps the current results on screen; the next ones simply arrive.
        emitAll(
            limit.flatMapLatest { size ->
                flow {
                    repository.find(text, filters, size).collect { found ->
                        emit(
                            if (found.hits.isEmpty()) SearchState.NoResults
                            else SearchState.Results(found.hits, found.total, found.corrected),
                        )
                    }
                }
            },
        )
    }.catch { emit(SearchState.Error) }

    fun setQuery(value: String) {
        if (value == query.value) return
        limit.value = PAGE_SIZE
        saved["query"] = value
    }

    fun loadMore() {
        val current = state.value as? SearchState.Results ?: return
        if (current.hasMore) limit.value = current.items.size + PAGE_SIZE
    }

    fun retry() { attempt.value++ }

    fun retryFailedOcr() {
        viewModelScope.launch {
            try {
                repository.retryFailedOcr()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The count of failed images stays on screen, so the button can be used again.
            }
        }
    }
}
