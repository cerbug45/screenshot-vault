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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.baris.screenshotvault.data.importing.ImportState
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.feature.category.label

private const val HELD_FILL = 12

@Composable
fun GalleryRoute(onOpen: (Long) -> Unit, viewModel: GalleryViewModel = hiltViewModel()) {
    val grid by viewModel.grid.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    val selection = rememberSelection()
    StartAtTopWhenChanged(gridState, grid, options)
    val importing = importState is ImportState.Running || importState is ImportState.Paused
    val held = remember { HeldList<Screenshot>() }
    var refreshed by remember { mutableIntStateOf(0) }
    val live = refreshed.let { grid }
    val shown = if (live is GridState.Content) GridState.Content(held.update(live.items, importing, options, HELD_FILL)) else live
    val behind = live is GridState.Content && shown is GridState.Content && live.items.firstOrNull()?.id != shown.items.firstOrNull()?.id

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val all = (shown as? GridState.Content)?.items?.map { it.id }.orEmpty()
            if (selection.active) SelectionHeader(selection, all) else ScreenHeader(stringResource(R.string.nav_gallery)) {
                if (all.isNotEmpty()) TextButton(selection::start) { Text(stringResource(R.string.select)) }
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
            Box(Modifier.fillMaxSize()) {
                GridStateContent(
                    shown,
                    emptyMessage = when {
                        options.category != null -> R.string.empty_category
                        options.favoritesOnly -> R.string.empty_favorites
                        else -> R.string.empty_gallery
                    },
                    emptyIcon = if (options.favoritesOnly) R.drawable.ic_favorite_border else R.drawable.ic_gallery,
                    onRetry = viewModel::retry,
                    onOpen = onOpen,
                    gridState = gridState,
                    bottomSpace = if (selection.ids.isNotEmpty()) 96.dp else 16.dp,
                    selection = selection,
                )
                // Over the grid, so that its appearing moves nothing.
                if (behind) {
                    Button(
                        onClick = {
                            held.release()
                            refreshed++
                            gridState.requestScrollToItem(0)
                        },
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                    ) { Text(stringResource(R.string.gallery_show_new)) }
                }
            }
        }
        SelectionBar(selection, Modifier.align(Alignment.BottomCenter), options.category?.let { stringResource(it.label) })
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
