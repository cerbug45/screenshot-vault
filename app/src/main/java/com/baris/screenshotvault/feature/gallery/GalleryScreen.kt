package com.baris.screenshotvault.feature.gallery

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.ChoiceChip
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.feature.category.label

@Composable
fun GalleryRoute(onOpen: (Long) -> Unit, viewModel: GalleryViewModel = hiltViewModel()) {
    val grid by viewModel.grid.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val pick = rememberImagePicker(viewModel::import)
    val gridState = rememberLazyGridState()
    val selection = rememberSelection()
    StartAtTopWhenChanged(gridState, grid, options)
    // The button steps back to its icon once the user is looking through the images.
    val atTop by remember { derivedStateOf { gridState.firstVisibleItemIndex == 0 } }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selection.active) SelectionHeader(selection) else ScreenHeader(stringResource(R.string.nav_gallery)) {
                TextButton(onClick = viewModel::toggleSort) {
                    Icon(painterResource(R.drawable.ic_sort), contentDescription = null, Modifier.size(18.dp))
                    Text(
                        stringResource(if (options.sort == SortOrder.NEWEST) R.string.sort_newest else R.string.sort_oldest),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            Filters(options, categories, viewModel::showAll, viewModel::showFavoritesOnly, viewModel::showCategory)
            ImportBanner(
                importState,
                onCancel = viewModel::cancelImport,
                onResume = viewModel::resumeImport,
                onRetry = viewModel::retryImport,
                onDismiss = viewModel::dismissImport,
                modifier = Modifier.padding(start = ScreenEdge, end = ScreenEdge, bottom = 12.dp),
            )
            GridStateContent(
                grid,
                emptyMessage = when {
                    options.category != null -> R.string.empty_category
                    options.favoritesOnly -> R.string.empty_favorites
                    else -> R.string.empty_gallery
                },
                emptyIcon = if (options.favoritesOnly) R.drawable.ic_favorite_border else R.drawable.ic_gallery,
                onRetry = viewModel::retry,
                onOpen = onOpen,
                gridState = gridState,
                // Leaves room for the button below, so that it never hides the last images.
                bottomSpace = 96.dp,
                selection = selection,
            )
        }
        SelectionBar(selection, Modifier.align(Alignment.BottomCenter))
        if (!selection.active) ExtendedFloatingActionButton(
            onClick = pick,
            expanded = atTop,
            icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.import_images)) },
            text = { Text(stringResource(R.string.import_images)) },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

/**
 * Another order or filter starts at its first image. Left alone, the grid would look for the image it was showing and
 * end up somewhere in the middle. It waits for the new images, as [options] change a moment before them.
 */
@Composable
private fun StartAtTopWhenChanged(gridState: LazyGridState, grid: GridState, options: GalleryOptions) {
    val shown = remember { arrayOf(grid, options) }
    SideEffect {
        if (shown[0] === grid) return@SideEffect
        shown[0] = grid
        if (shown[1] != options) gridState.requestScrollToItem(0)
        shown[1] = options
    }
}

/** Favorites and a category can be on together; "All" turns both off. */
@Composable
private fun Filters(
    options: GalleryOptions,
    categories: List<CatalogCategory>,
    onAll: () -> Unit,
    onFavorites: (Boolean) -> Unit,
    onCategory: (CatalogCategory?) -> Unit,
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ChoiceChip(
            selected = !options.favoritesOnly && options.category == null,
            onClick = onAll,
            label = stringResource(R.string.filter_all),
        )
        ChoiceChip(
            selected = options.favoritesOnly,
            onClick = { onFavorites(!options.favoritesOnly) },
            label = stringResource(R.string.filter_favorites),
            icon = if (options.favoritesOnly) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
        )
        categories.forEach { category ->
            val selected = options.category == category
            ChoiceChip(
                selected = selected,
                onClick = { onCategory(if (selected) null else category) },
                label = stringResource(category.label),
            )
        }
    }
}
