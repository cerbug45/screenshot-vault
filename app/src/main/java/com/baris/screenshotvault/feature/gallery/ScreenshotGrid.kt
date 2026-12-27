package com.baris.screenshotvault.feature.gallery

import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.domain.model.Screenshot

const val TAG_CELL = "screenshot-cell"

@Composable
fun ScreenshotGrid(
    items: List<Screenshot>,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    bottomSpace: Dp = 24.dp,
    selection: Selection? = null,
    onEndReached: () -> Unit = {},
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(108.dp),
        modifier = modifier.fillMaxSize(),
        state = gridState,
        contentPadding = PaddingValues(start = ScreenEdge, top = 4.dp, end = ScreenEdge, bottom = bottomSpace),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items, key = { it.id }) { item ->
            if (item.id == items.last().id) LaunchedEffect(items.size) { onEndReached() }
            val cell = Modifier.testTag(TAG_CELL).aspectRatio(3f / 4f)
            if (selection == null) {
                ScreenshotThumbnail(item, onOpen, cell)
            } else {
                ScreenshotThumbnail(
                    item, if (selection.active) selection::toggle else onOpen, cell, item.id in selection.ids, selection::toggle,
                )
            }
        }
    }
}

/**
 * One screenshot in a grid or a row. Its file name is read out but not shown, as it says little about the image. With
 * [onHold] it can be marked.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScreenshotThumbnail(
    item: Screenshot,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onHold: ((Long) -> Unit)? = null,
) {
    val shape = MaterialTheme.shapes.small
    Box(
        modifier.clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            // Most screenshots are white, or black, at the edges: without a line they would melt into the screen.
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .combinedClickable(
                onLongClickLabel = if (onHold == null) null else stringResource(R.string.image_selected),
                onLongClick = onHold?.let { { it(item.id) } },
            ) { onOpen(item.id) }
            .semantics { if (onHold != null) this.selected = selected },
    ) {
        var failed by remember(item.uri) { mutableStateOf(false) }
        // Coil decodes at the cell's size, never at the original resolution.
        AsyncImage(
            model = item.uri,
            contentDescription = item.displayName,
            contentScale = ContentScale.Crop,
            // The top of a screenshot says which app or page it shows.
            alignment = Alignment.TopCenter,
            onError = { failed = true },
            onSuccess = { failed = false },
            modifier = Modifier.fillMaxSize(),
        )
        if (failed) {
            Icon(
                painterResource(R.drawable.ic_broken),
                contentDescription = stringResource(R.string.image_unavailable_short),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (selected) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)))
            Icon(
                painterResource(R.drawable.ic_selected),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                    .background(MaterialTheme.colorScheme.surface, CircleShape).size(24.dp),
            )
        }
        if (item.isFavorite) {
            Icon(
                painterResource(R.drawable.ic_favorite),
                contentDescription = stringResource(R.string.filter_favorites),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                    .padding(5.dp).size(14.dp),
            )
        }
    }
}

/** Loading, error, empty and content states shared by the screens that show a grid. */
@Composable
fun GridStateContent(
    state: GridState,
    @StringRes emptyMessage: Int,
    onRetry: () -> Unit,
    onOpen: (Long) -> Unit,
    @DrawableRes emptyIcon: Int = R.drawable.ic_gallery,
    gridState: LazyGridState = rememberLazyGridState(),
    bottomSpace: Dp = 24.dp,
    selection: Selection? = null,
    onEndReached: () -> Unit = {},
) {
    when (state) {
        GridState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        GridState.Error -> EmptyState(R.drawable.ic_broken, stringResource(R.string.load_error)) {
            FilledTonalButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
        }
        is GridState.Content -> if (state.items.isEmpty()) {
            EmptyState(emptyIcon, stringResource(emptyMessage))
        } else {
            ScreenshotGrid(state.items, onOpen, gridState = gridState, bottomSpace = bottomSpace, selection = selection, onEndReached = onEndReached)
        }
    }
}
