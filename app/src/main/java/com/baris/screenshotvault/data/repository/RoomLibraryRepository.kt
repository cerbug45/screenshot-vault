package com.baris.screenshotvault.data.repository

import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.domain.model.LibraryStats
import com.baris.screenshotvault.domain.repository.LibraryRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class RoomLibraryRepository @Inject constructor(private val dao: ScreenshotDao) : LibraryRepository {
    override fun observeStats(): Flow<LibraryStats> =
        combine(dao.observeCount(), dao.observeFavoriteCount()) { total, favorites -> LibraryStats(total, favorites) }
}
