package com.baris.screenshotvault.feature.favorites

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.feature.gallery.GridStateContent

@Composable
fun FavoritesRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: FavoritesViewModel = hiltViewModel()) {
    val grid by viewModel.grid.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.nav_favorites), onBack)
        GridStateContent(
            grid,
            R.string.empty_favorites,
            onRetry = viewModel::retry,
            onOpen = onOpen,
            emptyIcon = R.drawable.ic_favorite_border,
        )
    }
}
