package com.baris.screenshotvault.feature.home

import kotlinx.coroutines.flow.onStart
import com.baris.screenshotvault.domain.model.OcrProgress
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.data.analysis.AnalysisSettings
import com.baris.screenshotvault.data.importing.ImportManager
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.LibraryStats
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.repository.LibraryRepository
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

private const val RECENT = 12
private const val TOP_CATEGORIES = 4

data class HomeState(
    val stats: LibraryStats,
    val recent: List<Screenshot>,
    /** The fullest categories with how many images each has. */
    val categories: List<Pair<CatalogCategory, Int>>,
    /** Images whose text is still to be read. */
    val reading: Int = 0,
    /** How long that will take, in milliseconds, or null if it cannot be told yet. */
    val timeLeft: Long? = null,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    library: LibraryRepository,
    screenshots: ScreenshotRepository,
    val imports: ImportManager,
    private val analysis: AnalysisSettings,
) : ViewModel() {
    private val timeLeft = TimeLeft(System::currentTimeMillis)

    /** Null until the database has answered, so the UI never shows a made-up zero. */
    val state: StateFlow<HomeState?> = combine(
        library.observeStats(),
        screenshots.observeRecent(RECENT),
        screenshots.observeCategoryCounts(),
        screenshots.observeOcrProgress().onStart { emit(OcrProgress(0, 0, 0)) },
    ) { stats, recent, counts, progress -> HomeState(stats, recent, fullest(counts), progress.waiting, timeLeft.after(progress.completed + progress.failed, progress.waiting)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Whether reading goes on while the app is closed. */
    val readsInBackground: Boolean get() = analysis.inBackground

    private fun fullest(counts: Map<CatalogCategory, Int>) = CatalogCategory.sorted
        .map { it to (counts[it] ?: 0) }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }
        .take(TOP_CATEGORIES)
}
