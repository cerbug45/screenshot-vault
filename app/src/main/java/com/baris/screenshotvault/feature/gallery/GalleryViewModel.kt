package com.baris.screenshotvault.feature.gallery

import com.baris.screenshotvault.domain.model.CatalogCategory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.data.importing.ImportManager
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

private const val REDRAW_INTERVAL_MS = 500L

data class GalleryOptions(
    val favoritesOnly: Boolean = false,
    val sort: SortOrder = SortOrder.NEWEST,
    val category: CatalogCategory? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GalleryViewModel @Inject constructor(
    private val repository: ScreenshotRepository,
    private val importManager: ImportManager,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val favoritesOnly = saved.getStateFlow("favoritesOnly", false)
    private val oldestFirst = saved.getStateFlow("oldestFirst", false)
    private val categoryKey = saved.getStateFlow<String?>("category", null)
    private val attempt = MutableStateFlow(0)

    val options: StateFlow<GalleryOptions> = combine(favoritesOnly, oldestFirst, categoryKey, ::toOptions)
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            toOptions(favoritesOnly.value, oldestFirst.value, categoryKey.value),
        )

    val grid: StateFlow<GridState> = combine(options, attempt) { options, _ -> options }
        .flatMapLatest {
            repository.observe(it.favoritesOnly, it.sort, it.category).conflate()
                .transform { rows ->
                    emit(rows)
                    delay(REDRAW_INTERVAL_MS)
                }
                .asGridState()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GridState.Loading)

    /** Only the categories that have something in them, so that no filter leads to an empty screen. */
    val categories: StateFlow<List<CatalogCategory>> = combine(repository.observeCategoryCounts(), options) { counts, options ->
        CatalogCategory.sorted.filter { (counts[it] ?: 0) > 0 || it == options.category }
    }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val importState = importManager.state

    private fun toOptions(favorites: Boolean, oldest: Boolean, category: String?) =
        GalleryOptions(favorites, if (oldest) SortOrder.OLDEST else SortOrder.NEWEST, CatalogCategory.fromKey(category))

    fun showCategory(category: CatalogCategory?) { saved["category"] = category?.key }

    fun showAll() {
        showFavoritesOnly(false)
        showCategory(null)
    }

    fun showFavoritesOnly(value: Boolean) { saved["favoritesOnly"] = value }
    fun toggleSort() { saved["oldestFirst"] = !oldestFirst.value }
    fun retry() { attempt.value++ }
    fun import(uris: List<String>) = importManager.import(uris)
    fun dismissImport() { importManager.dismiss() }
    fun cancelImport() { importManager.cancel() }
    fun resumeImport() { importManager.resume() }
    fun retryImport() { importManager.retryFailed() }
}
