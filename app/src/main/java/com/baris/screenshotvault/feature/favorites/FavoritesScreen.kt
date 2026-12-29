package com.baris.screenshotvault.feature.favorites

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.feature.gallery.ImagesScreen

@Composable
fun FavoritesRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: FavoritesViewModel = hiltViewModel()) {
    val grid by viewModel.grid.collectAsStateWithLifecycle()
    ImagesScreen(stringResource(R.string.nav_favorites), grid, R.string.empty_favorites, R.drawable.ic_favorite_border, onBack, onOpen, viewModel::retry)
}
