package com.baris.screenshotvault.feature.review

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.InsightDao
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.gallery.GridState
import com.baris.screenshotvault.feature.gallery.GridStateContent
import com.baris.screenshotvault.feature.gallery.asGridState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

/** A category less certain than this is offered for a look. One strong word in the text alone scores 0.6. */
const val SURE_CATEGORY = 0.65f
private const val MOST = 500

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReviewViewModel @Inject constructor(insights: InsightDao, repository: ScreenshotRepository) : ViewModel() {
    private val attempt = MutableStateFlow(0)

    val grid: StateFlow<GridState> = attempt
        .flatMapLatest { repository.observeByIds(insights.observeUncertain(SURE_CATEGORY, MOST)).asGridState() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GridState.Loading)

    fun retry() { attempt.value++ }
}

/** Images analysis could not file for certain. Choosing a category on the detail screen settles one for good. */
@Composable
fun ReviewRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: ReviewViewModel = hiltViewModel()) {
    val grid by viewModel.grid.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.review_title), onBack)
        GridStateContent(grid, R.string.review_empty, viewModel::retry, onOpen, emptyIcon = R.drawable.ic_check)
    }
}
