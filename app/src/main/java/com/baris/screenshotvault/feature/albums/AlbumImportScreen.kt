package com.baris.screenshotvault.feature.albums

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.premium.PremiumFeature
import com.baris.screenshotvault.feature.lock.LocalLockController
import com.baris.screenshotvault.feature.premium.PremiumMark
import com.baris.screenshotvault.feature.premium.isUnlocked
import com.baris.screenshotvault.feature.premium.premiumGate

/** Folders as albums. [onImportStarted] returns to the gallery, where progress is shown. */
@Composable
fun AlbumImportRoute(onBack: () -> Unit, onImportStarted: () -> Unit, pickAtOnce: Boolean = false, viewModel: AlbumImportViewModel = hiltViewModel()) {
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val open by viewModel.open.collectAsStateWithLifecycle()
    val watched by viewModel.watched.collectAsStateWithLifecycle()
    val gate = premiumGate(PremiumFeature.WATCH)
    val context = LocalContext.current
    // Kept across recreation, as the system may destroy the screen while its folder picker is open.
    var reconnecting by rememberSaveable { mutableStateOf<Long?>(null) }
    val lock = LocalLockController.current.appLock
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val old = folders.firstOrNull { it.id == reconnecting }
        reconnecting = null
        if (tree != null) lock.whenUnlocked {
            if (old != null) viewModel.reconnect(old, tree.toString()) else viewModel.pick(tree.toString())
        }
    }
    fun choose(reconnect: Long?) {
        reconnecting = reconnect
        try {
            picker.launch(null)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.error_folder_unsupported, Toast.LENGTH_LONG).show()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    // Whoever has just said "folder" is not asked to say it again.
    var isAsked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (pickAtOnce && !isAsked) {
            isAsked = true
            choose(null)
        }
    }

    val folder = open
    if (folder == null) {
        Folders(
            folders, onBack, onChoose = { choose(it) }, onOpen = { viewModel.show(it.treeUri, it.id) }, onRemove = viewModel::remove,
            onRescan = {
                viewModel.rescan(it)
                onImportStarted()
            },
            watched = watched.keys, onWatch = { row, on -> gate { viewModel.setWatched(row.id, on) } },
        )
    } else {
        BackHandler(onBack = viewModel::close)
        FolderContent(folder, viewModel, onImportStarted)
    }
}

@Composable
internal fun Folders(
    folders: List<FolderRow>,
    onBack: () -> Unit,
    onChoose: (reconnect: Long?) -> Unit,
    onOpen: (FolderRow) -> Unit,
    onRemove: (Long) -> Unit,
    onRescan: (FolderRow) -> Unit = {},
    watched: Set<Long> = emptySet(),
    onWatch: (FolderRow, Boolean) -> Unit = { _, _ -> },
) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.albums_title), onBack) {
            if (folders.isNotEmpty()) {
                TextButton(onClick = { onChoose(null) }) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(18.dp))
                    Text(stringResource(R.string.albums_add_folder), Modifier.padding(start = 8.dp))
                }
            }
        }
        if (folders.isEmpty()) {
            EmptyState(R.drawable.ic_folder, stringResource(R.string.albums_empty)) {
                Button(onClick = { onChoose(null) }) { Text(stringResource(R.string.albums_add_folder)) }
            }
            return@Column
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = ScreenEdge, top = 4.dp, end = ScreenEdge, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(folders, key = { it.id }) {
                Folder(it, it.id in watched, { on -> onWatch(it, on) }, { onChoose(it.id) }, { onOpen(it) }, { onRemove(it.id) }, { onRescan(it) })
            }
        }
    }
}

@Composable
private fun Folder(row: FolderRow, watched: Boolean, onWatch: (Boolean) -> Unit, onReconnect: () -> Unit, onOpen: () -> Unit, onRemove: () -> Unit, onRescan: () -> Unit) {
    val count = row.count
    Group {
        GroupRow(
            row.name,
            Modifier.clickable(enabled = row.accessible, onClick = onOpen),
            icon = R.drawable.ic_folder,
            text = if (count != null) pluralStringResource(R.plurals.albums_photo_count, count, count) else null,
        ) { if (row.accessible) Chevron() }
        if (count == null) {
            Text(
                stringResource(R.string.albums_access_lost),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (count != null) {
            val isOn = watched && isUnlocked(PremiumFeature.WATCH)
            GroupRow(
                stringResource(R.string.albums_watch), Modifier.toggleable(isOn, role = Role.Switch, onValueChange = onWatch),
                text = stringResource(R.string.albums_watch_text),
            ) {
                PremiumMark(PremiumFeature.WATCH)
                Switch(isOn, onCheckedChange = null)
            }
        }
        Row(Modifier.padding(horizontal = 8.dp)) {
            if (count == null) TextButton(onClick = onReconnect) { Text(stringResource(R.string.albums_reconnect)) }
            if (count != null) TextButton(onClick = onRescan) { Text(stringResource(R.string.albums_rescan)) }
            TextButton(onClick = onRemove) { Text(stringResource(R.string.albums_remove)) }
        }
    }
}

@Composable
private fun FolderContent(folder: OpenFolder, viewModel: AlbumImportViewModel, onImportStarted: () -> Unit) {
    FolderImages(
        folder,
        onBack = viewModel::close,
        onSubfolders = viewModel::includeSubfolders,
        onToggle = viewModel::toggle,
        onSelectAll = viewModel::selectAll,
        onClear = viewModel::clearSelection,
        onImportSelected = {
            viewModel.importSelected()
            onImportStarted()
        },
        onImportAll = {
            viewModel.importAll()
            onImportStarted()
        },
    )
}

@Composable
internal fun FolderImages(
    folder: OpenFolder,
    onBack: () -> Unit,
    onSubfolders: (Boolean) -> Unit,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onImportSelected: () -> Unit,
    onImportAll: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(folder.name, onBack)
        Row(
            Modifier.fillMaxWidth()
                .toggleable(folder.includeSubfolders, role = Role.Switch, onValueChange = onSubfolders)
                .heightIn(min = 48.dp).padding(horizontal = ScreenEdge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.albums_include_subfolders), Modifier.weight(1f))
            Switch(folder.includeSubfolders, onCheckedChange = null)
        }
        val message = when {
            folder.loading -> R.string.albums_scanning
            folder.error == FolderError.UNAVAILABLE -> R.string.error_folder_unavailable
            folder.error == FolderError.UNSUPPORTED -> R.string.error_folder_unsupported
            folder.images.isEmpty() -> R.string.albums_folder_empty
            else -> null
        }
        if (message != null) {
            EmptyState(R.drawable.ic_folder, stringResource(message)) {
                if (folder.loading) CircularProgressIndicator()
            }
            return@Column
        }
        Row(Modifier.padding(start = ScreenEdge, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.albums_selected_count, folder.selected.size, folder.selected.size),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClear, enabled = folder.selected.isNotEmpty()) {
                Text(stringResource(R.string.albums_clear_selection))
            }
            TextButton(onClick = onSelectAll) { Text(stringResource(R.string.albums_select_all)) }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = ScreenEdge, end = ScreenEdge, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(folder.images, key = { it.uri }) { image ->
                Selectable(image.uri, image.name, image.uri in folder.selected) { onToggle(image.uri) }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 8.dp)) {
            Button(onClick = onImportSelected, enabled = folder.selected.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.albums_import_selected))
            }
            TextButton(onClick = onImportAll, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.albums_import_all))
            }
        }
    }
}

@Composable
private fun Selectable(uri: String, name: String, selected: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    Box(
        Modifier.aspectRatio(3f / 4f).clip(shape).background(colors.surfaceContainerHighest)
            .border(if (selected) 3.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant, shape)
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() }),
    ) {
        // Decoded at the cell's size, and only while on screen.
        AsyncImage(uri, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        val mark = Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp)
        if (selected) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = colors.onPrimary,
                modifier = mark.background(colors.primary, CircleShape).padding(4.dp),
            )
        } else {
            Box(mark.background(colors.surface.copy(alpha = 0.7f), CircleShape).border(2.dp, colors.outline, CircleShape))
        }
    }
}
