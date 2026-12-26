package com.baris.screenshotvault.feature.category

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Category
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.gallery.GridState
import com.baris.screenshotvault.feature.gallery.asGridState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class CategoriesViewModel @Inject constructor(repository: ScreenshotRepository) : ViewModel() {
    /** Null until the database has answered. */
    val counts: StateFlow<Map<CatalogCategory, Int>?> = repository.observeCategoryCounts()
        .catch { emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CategoryViewModel @Inject constructor(
    saved: SavedStateHandle,
    repository: ScreenshotRepository,
) : ViewModel() {
    val category: Category = Category.fromKey(saved["key"]) ?: Category.OTHER
    private val attempt = MutableStateFlow(0)

    val grid: StateFlow<GridState> = attempt
        .flatMapLatest { repository.observe(false, SortOrder.NEWEST, category).asGridState() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GridState.Loading)

    fun retry() { attempt.value++ }
}
