package com.baris.screenshotvault.feature.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.OcrProgress
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import dagger.hilt.android.lifecycle.HiltViewModel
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
    data class Results(val items: List<Screenshot>, val hasMore: Boolean) : SearchState
}

private const val PAGE_SIZE = 60
private const val TYPING_PAUSE_MS = 250L
private const val SUGGESTIONS = 6

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: ScreenshotRepository,
    private val saved: SavedStateHandle,
) : ViewModel() {
    val query: StateFlow<String> = saved.getStateFlow("query", "")

    private val limit = MutableStateFlow(PAGE_SIZE)
    private val attempt = MutableStateFlow(0)

    val state: StateFlow<SearchState> = combine(query, attempt) { text, _ -> text }
        .flatMapLatest { text -> if (text.isBlank()) flow { emit(SearchState.Idle) } else results(text) }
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

    private fun results(text: String): Flow<SearchState> = flow {
        emit(SearchState.Loading)
        delay(TYPING_PAUSE_MS)
        // Growing the page keeps the current results on screen; the next ones simply arrive.
        emitAll(
            limit.flatMapLatest { size ->
                flow {
                    repository.search(text, size).collect { items ->
                        emit(
                            if (items.isEmpty()) SearchState.NoResults
                            else SearchState.Results(items, hasMore = items.size == size),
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
