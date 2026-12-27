package com.baris.screenshotvault.feature.home

import com.baris.screenshotvault.feature.collections.Tool
import androidx.compose.material3.FilledIconButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.IconBadge
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.feature.category.CategoryTiles
import com.baris.screenshotvault.feature.gallery.ImportBanner
import com.baris.screenshotvault.feature.gallery.ScreenshotThumbnail
import com.baris.screenshotvault.feature.gallery.rememberImagePicker
import java.text.NumberFormat

private val THUMBNAIL_WIDTH = 108.dp
private val THUMBNAIL_HEIGHT = 144.dp

/** Where Home leads. Each is a tab or a screen that also exists elsewhere; Home only makes it one tap away. */
class HomeActions(
    val onSearch: () -> Unit,
    val onTool: (Tool) -> Unit,
    val onSettings: () -> Unit,
    val onGallery: () -> Unit,
    val onFavorites: () -> Unit,
    val onAlbums: () -> Unit,
    val onCollections: () -> Unit,
    val onOpen: (Long) -> Unit,
    val onCategory: (CatalogCategory) -> Unit,
)

@Composable
fun HomeRoute(actions: HomeActions, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val importState by viewModel.imports.state.collectAsStateWithLifecycle()
    val pick = rememberImagePicker { viewModel.imports.import(it) }
    HomeScreen(state, actions, onImport = pick, glance = { Glance(actions.onTool) }) {
        ImportBanner(
            importState,
            onCancel = viewModel.imports::cancel,
            onResume = viewModel.imports::resume,
            onRetry = viewModel.imports::retryFailed,
            onDismiss = viewModel.imports::dismiss,
            modifier = Modifier.padding(horizontal = ScreenEdge),
        )
    }
}

@Composable
internal fun HomeScreen(
    state: HomeState?,
    actions: HomeActions,
    onImport: () -> Unit,
    glance: @Composable () -> Unit = {},
    importStatus: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = ScreenEdge, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = actions.onSettings) {
                Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings))
            }
        }
        Text(
            stringResource(R.string.home_tagline),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = ScreenEdge, top = 8.dp, end = ScreenEdge, bottom = 20.dp),
        )
        SearchBar(actions.onSearch) { actions.onTool(Tool.ASSISTANT) }
        Spacer(Modifier.height(16.dp))
        importStatus()
        when {
            state == null -> Unit // Only for a moment, so nothing is drawn that would then jump.
            state.stats.total == 0 -> Welcome(onImport, actions.onAlbums)
            else -> Library(state, actions, onImport, glance)
        }
    }
}

/** Looks like the field on the search screen, and opens it. */
@Composable
private fun SearchBar(onClick: () -> Unit, onAssistant: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenEdge),
    ) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(painterResource(R.drawable.ic_search), contentDescription = null)
            Text(
                stringResource(R.string.home_search_hint),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            FilledIconButton(onAssistant) { Icon(painterResource(R.drawable.ic_assistant), stringResource(R.string.assistant_title)) }
        }
    }
}

/** The first thing to do in an empty library. */
@Composable
private fun Welcome(onImport: () -> Unit, onAlbums: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        IconBadge(R.drawable.ic_gallery)
        Text(
            stringResource(R.string.empty_gallery),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Button(onClick = onImport, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(18.dp))
                Text(stringResource(R.string.import_images), Modifier.padding(start = 8.dp))
            }
            TextButton(onClick = onAlbums) { Text(stringResource(R.string.albums_add_folder)) }
        }
    }
}

@Composable
private fun Library(state: HomeState, actions: HomeActions, onImport: () -> Unit, glance: @Composable () -> Unit) {
    Row(
        Modifier.padding(start = ScreenEdge, top = 8.dp, end = ScreenEdge).height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Stat(state.stats.total, stringResource(R.string.home_total), actions.onGallery, Modifier.weight(1f).fillMaxHeight())
        Stat(state.stats.favorites, stringResource(R.string.home_favorites), actions.onFavorites, Modifier.weight(1f).fillMaxHeight())
    }
    glance()
    SectionTitle(
        stringResource(R.string.home_recent),
        Modifier.padding(start = ScreenEdge, top = 12.dp, end = 8.dp),
        action = stringResource(R.string.see_all),
        onAction = actions.onGallery,
    )
    LazyRow(contentPadding = PaddingValues(horizontal = ScreenEdge), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "import") { ImportTile(onImport) }
        items(state.recent, key = { it.id }) {
            ScreenshotThumbnail(it, actions.onOpen, Modifier.size(THUMBNAIL_WIDTH, THUMBNAIL_HEIGHT))
        }
    }
    if (state.categories.isNotEmpty()) {
        SectionTitle(
            stringResource(R.string.categories),
            Modifier.padding(start = ScreenEdge, top = 20.dp, end = 8.dp),
            action = stringResource(R.string.see_all),
            onAction = actions.onCollections,
        )
        CategoryTiles(state.categories, actions.onCategory, Modifier.padding(horizontal = ScreenEdge))
    }
}

@Composable
private fun Stat(value: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick, modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(NumberFormat.getIntegerInstance().format(value), style = MaterialTheme.typography.headlineSmall)
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** First in the row, so that adding more is always in the same place. */
@Composable
private fun ImportTile(onClick: () -> Unit) {
    val label = stringResource(R.string.import_images)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(THUMBNAIL_WIDTH, THUMBNAIL_HEIGHT).semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(28.dp))
        }
    }
}
