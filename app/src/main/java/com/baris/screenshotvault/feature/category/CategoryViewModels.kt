package com.baris.screenshotvault.feature.category

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.domain.model.CatalogCategory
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CategoryViewModel @Inject constructor(
    saved: SavedStateHandle,
    repository: ScreenshotRepository,
) : ViewModel() {
    val category: CatalogCategory = CatalogCategory.fromKey(saved["key"]) ?: CatalogCategory.OTHER
    private val attempt = MutableStateFlow(0)

    val grid: StateFlow<GridState> = attempt
        .flatMapLatest { repository.observe(false, SortOrder.NEWEST, category).asGridState() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GridState.Loading)

    fun retry() { attempt.value++ }
}
