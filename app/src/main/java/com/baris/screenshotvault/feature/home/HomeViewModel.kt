package com.baris.screenshotvault.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.domain.model.LibraryStats
import com.baris.screenshotvault.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class HomeViewModel @Inject constructor(repository: LibraryRepository) : ViewModel() {
    /** Null until the database has answered, so the UI never shows a made-up zero. */
    val stats: StateFlow<LibraryStats?> = repository.observeStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
