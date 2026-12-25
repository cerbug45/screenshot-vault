package com.baris.screenshotvault.domain.repository

import com.baris.screenshotvault.domain.model.LibraryStats
import kotlinx.coroutines.flow.Flow

interface LibraryRepository {
    fun observeStats(): Flow<LibraryStats>
}
