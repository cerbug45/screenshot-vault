package com.baris.screenshotvault.feature.gallery

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.data.importing.ImportManager
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

data class GalleryOptions(val favoritesOnly: Boolean = false, val sort: SortOrder = SortOrder.NEWEST)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GalleryViewModel @Inject constructor(
    private val repository: ScreenshotRepository,
    private val importManager: ImportManager,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val favoritesOnly = saved.getStateFlow("favoritesOnly", false)
    private val oldestFirst = saved.getStateFlow("oldestFirst", false)
    private val attempt = MutableStateFlow(0)

    val options: StateFlow<GalleryOptions> = combine(favoritesOnly, oldestFirst, ::toOptions)
        .stateIn(viewModelScope, SharingStarted.Eagerly, toOptions(favoritesOnly.value, oldestFirst.value))

    val grid: StateFlow<GridState> = combine(options, attempt) { options, _ -> options }
        .flatMapLatest { repository.observe(it.favoritesOnly, it.sort).asGridState() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GridState.Loading)

    val importState = importManager.state

    private fun toOptions(favorites: Boolean, oldest: Boolean) =
        GalleryOptions(favorites, if (oldest) SortOrder.OLDEST else SortOrder.NEWEST)

    fun showFavoritesOnly(value: Boolean) { saved["favoritesOnly"] = value }
    fun toggleSort() { saved["oldestFirst"] = !oldestFirst.value }
    fun retry() { attempt.value++ }
    fun import(uris: List<String>) = importManager.import(uris)
    fun dismissImport() { importManager.dismiss() }
}
