package com.baris.screenshotvault.feature.gallery

import com.baris.screenshotvault.domain.model.Screenshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

sealed interface GridState {
    data object Loading : GridState
    data object Error : GridState
    data class Content(val items: List<Screenshot>) : GridState
}

fun Flow<List<Screenshot>>.asGridState(): Flow<GridState> =
    map<List<Screenshot>, GridState> { GridState.Content(it) }.catch { emit(GridState.Error) }
