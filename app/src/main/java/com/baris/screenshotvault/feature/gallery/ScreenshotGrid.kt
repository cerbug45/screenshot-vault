package com.baris.screenshotvault.feature.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.baris.screenshotvault.R
import com.baris.screenshotvault.domain.model.Screenshot

const val TAG_CELL = "screenshot-cell"

@Composable
fun ScreenshotGrid(
    items: List<Screenshot>,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onEndReached: () -> Unit = {},
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(112.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { it.id }) { item ->
            if (item.id == items.last().id) LaunchedEffect(items.size) { onEndReached() }
            Cell(item, onOpen)
        }
    }
}

@Composable
private fun Cell(item: Screenshot, onOpen: (Long) -> Unit) {
    Column(Modifier.testTag(TAG_CELL).clip(MaterialTheme.shapes.medium).clickable { onOpen(item.id) }) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            var failed by remember(item.uri) { mutableStateOf(false) }
            // Coil decodes at the cell's size, never at the original resolution.
            AsyncImage(
                model = item.uri,
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                onSuccess = { failed = false },
                modifier = Modifier.fillMaxSize(),
            )
            if (failed) {
                Text(
                    stringResource(R.string.image_unavailable_short),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(8.dp),
                )
            }
            if (item.isFavorite) {
                Icon(
                    painterResource(R.drawable.ic_favorite),
                    contentDescription = stringResource(R.string.favorite),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.large)
                        .padding(4.dp).size(16.dp),
                )
            }
        }
        Text(
            item.displayName,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )
    }
}

/** Loading, error, empty and content states shared by Gallery and Favorites. */
@Composable
fun GridStateContent(state: GridState, emptyMessage: Int, onRetry: () -> Unit, onOpen: (Long) -> Unit) {
    when {
        state is GridState.Content && state.items.isNotEmpty() -> ScreenshotGrid(state.items, onOpen)
        else -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            when (state) {
                GridState.Loading -> CircularProgressIndicator()
                GridState.Error -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.load_error), textAlign = TextAlign.Center)
                    Button(onClick = onRetry, modifier = Modifier.padding(top = 12.dp)) {
                        Text(stringResource(R.string.retry))
                    }
                }
                is GridState.Content -> Text(
                    stringResource(emptyMessage),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
