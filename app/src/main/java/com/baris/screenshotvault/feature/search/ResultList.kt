package com.baris.screenshotvault.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.domain.model.SearchHit
import com.baris.screenshotvault.feature.category.label
import com.baris.screenshotvault.feature.detail.label
import com.baris.screenshotvault.feature.gallery.ScreenshotThumbnail
import com.baris.screenshotvault.feature.gallery.TAG_CELL

@Composable
internal fun ResultsHeader(results: SearchState.Results, asGrid: Boolean, onGrid: (Boolean) -> Unit, onSave: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = ScreenEdge, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val count = pluralStringResource(R.plurals.search_count, results.total, results.total)
        Text(
            results.corrected?.let { stringResource(R.string.search_corrected, it) } ?: count,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onSave) { Icon(painterResource(R.drawable.ic_smart), stringResource(R.string.smart_save_search)) }
        IconButton(onClick = { onGrid(!asGrid) }) {
            Icon(
                painterResource(if (asGrid) R.drawable.ic_list else R.drawable.ic_grid),
                stringResource(if (asGrid) R.string.view_list else R.string.view_grid),
            )
        }
    }
}

/** Each result with the line it was found by and the reasons it is here. */
@Composable
internal fun ResultList(hits: List<SearchHit>, onOpen: (Long) -> Unit, onEndReached: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(hits, key = { it.screenshot.id }) { hit ->
            if (hit.screenshot.id == hits.last().screenshot.id) LaunchedEffect(hits.size) { onEndReached() }
            Hit(hit, onOpen)
        }
    }
}

@Composable
private fun Hit(hit: SearchHit, onOpen: (Long) -> Unit) {
    val item = hit.screenshot
    Row(
        Modifier.testTag(TAG_CELL).fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onOpen(item.id) }
            .padding(horizontal = ScreenEdge, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenshotThumbnail(item, onOpen, Modifier.size(66.dp, 88.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                hit.snippet ?: item.category?.let { stringResource(it.label) } ?: item.format.label?.let { stringResource(it) } ?: item.displayName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val reasons = hit.reasons.mapNotNull { it.shown() }
            if (reasons.isNotEmpty()) {
                Text(
                    reasons.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
