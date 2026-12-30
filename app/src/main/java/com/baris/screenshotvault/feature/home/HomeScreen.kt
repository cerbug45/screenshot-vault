package com.baris.screenshotvault.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.IconBadge
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.premium.AdPlacement
import com.baris.screenshotvault.data.backup.BackupLog
import com.baris.screenshotvault.data.importing.ImportState
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.feature.category.CategoryCard
import com.baris.screenshotvault.feature.collections.Tool
import com.baris.screenshotvault.feature.gallery.HeldList
import com.baris.screenshotvault.feature.gallery.ImportBanner
import com.baris.screenshotvault.feature.gallery.rememberImagePicker
import com.baris.screenshotvault.feature.premium.AdBanner
import java.text.NumberFormat
import kotlin.math.roundToInt

/** During an import the row fills up to this many and then keeps still until it is over. */
private const val FILL = 6
const val TAG_HOME = "home"

/** Where Home leads. Each is a tab or a screen that also exists elsewhere; Home only makes it one tap away. */
class HomeActions(
    val onSearch: () -> Unit,
    val onTool: (Tool) -> Unit,
    val onSettings: () -> Unit,
    val onGallery: () -> Unit,
    val onAlbums: () -> Unit,
    val onCollections: () -> Unit,
    val onOpen: (Long) -> Unit,
    val onCategory: (CatalogCategory) -> Unit,
    val onBackup: () -> Unit,
)

@Composable
fun HomeRoute(actions: HomeActions, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val importState by viewModel.imports.state.collectAsStateWithLifecycle()
    val pick = rememberImagePicker { viewModel.imports.import(it) }
    HomeScreen(state, actions, onImport = pick, importing = importState is ImportState.Running || importState is ImportState.Paused, glance = { Glance(actions.onTool) }, progressNotice = { ProgressNotice(viewModel.readsInBackground) }) {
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

/** From top to bottom: find something, see what is new, what is due today, and the ways into the library. */
@Composable
internal fun HomeScreen(
    state: HomeState?,
    actions: HomeActions,
    onImport: () -> Unit,
    importing: Boolean = false,
    glance: @Composable () -> Unit = {},
    progressNotice: @Composable () -> Unit = {},
    importStatus: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().testTag(TAG_HOME).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Header(actions.onSettings)
        SearchBar(actions.onSearch)
        importStatus()
        if (state == null) return@Column // Only for a moment, so nothing is drawn that would then jump.
        val isEmpty = state.stats.total == 0
        // Kept in an empty library too: it is the way to the screen that shows an import.
        Heading(stringResource(R.string.home_photos), state.stats.total, actions.onGallery)
        if (isEmpty) Welcome(onImport, actions.onAlbums) else Recent(state.recent, importing, actions.onOpen)
        if (state.reading > 0) Reading(state.stats.total - state.reading, state.stats.total, state.timeLeft, progressNotice)
        if (!isEmpty) glance()
        SectionTitle(
            stringResource(R.string.home_albums), Modifier.padding(start = ScreenEdge, top = 12.dp, end = 8.dp),
            action = stringResource(R.string.see_all), onAction = actions.onCollections,
        )
        val albums = state.categories.ifEmpty { CatalogCategory.sorted.take(6).map { it to 0 } }
        LazyRow(contentPadding = PaddingValues(horizontal = ScreenEdge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(albums, key = { it.first.id }) { (category, count) -> CategoryCard(category, count, actions.onCategory, Modifier.width(112.dp)) }
        }
        BackupReminder(state.stats.total, actions.onBackup)
        AdBanner(AdPlacement.HOME, Modifier.padding(start = ScreenEdge, top = 28.dp, end = ScreenEdge))
    }
}

@Composable
private fun Header(onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = ScreenEdge, top = 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f).semantics { heading() })
        IconButton(onSettings, Modifier.size(48.dp)) { Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings)) }
    }
}

/** Looks like the field it leads to, so that it needs no explaining. */
@Composable
private fun SearchBar(onClick: () -> Unit) {
    Surface(
        onClick, Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp), shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_search), contentDescription = null)
            Text(stringResource(R.string.home_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A heading that is a button as a whole and says how much is behind it. */
@Composable
private fun Heading(title: String, count: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = ScreenEdge),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(NumberFormat.getIntegerInstance().format(count), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Chevron()
    }
}

/** The newest images, small enough to see several at once. */
@Composable
private fun Recent(recent: List<Screenshot>, importing: Boolean, onOpen: (Long) -> Unit) {
    val held = remember { HeldList<Screenshot>() }
    val shown = held.update(recent, importing, Unit, FILL)
    LazyRow(contentPadding = PaddingValues(horizontal = ScreenEdge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(shown, key = { it.id }) { item ->
            AsyncImage(
                model = item.uri, contentDescription = item.displayName, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
                modifier = Modifier.size(width = 112.dp, height = 168.dp).clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable { onOpen(item.id) },
            )
        }
    }
}

/** Only while there are texts left to read: until then search cannot find everything. */
@Composable
private fun Reading(done: Int, total: Int, timeLeft: Long?, notice: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = ScreenEdge, top = 16.dp, end = ScreenEdge), Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.ocr_progress, done.coerceAtLeast(0), total),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator({ done.coerceAtLeast(0).toFloat() / total }, Modifier.fillMaxWidth())
        timeLeft?.let { Text(timeLeftText(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        notice()
    }
}

@Composable
private fun timeLeftText(milliseconds: Long): String {
    val minutes = (milliseconds / 60_000f).roundToInt()
    return when {
        minutes < 1 -> stringResource(R.string.time_left_soon)
        minutes < 90 -> pluralStringResource(R.plurals.time_left_minutes, minutes, minutes)
        else -> (minutes / 60f).roundToInt().let { pluralStringResource(R.plurals.time_left_hours, it, it) }
    }
}

/** Appears when there is something to lose and no backup of it from the last weeks. */
@Composable
private fun BackupReminder(images: Int, onClick: () -> Unit) {
    val context = LocalContext.current
    if (!BackupLog.isDue(BackupLog.last(context), images, System.currentTimeMillis())) return
    Group(Modifier.padding(start = ScreenEdge, top = 20.dp, end = ScreenEdge)) {
        GroupRow(stringResource(R.string.home_backup_title), Modifier.clickable(onClick = onClick), R.drawable.ic_backup, stringResource(R.string.home_backup_subtitle)) { Chevron() }
    }
}

/** The first thing to do in an empty library. */
@Composable
private fun Welcome(onImport: () -> Unit, onAlbums: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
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
