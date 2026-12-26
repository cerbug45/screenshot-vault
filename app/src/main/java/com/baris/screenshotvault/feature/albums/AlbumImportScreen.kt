package com.baris.screenshotvault.feature.albums

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.baris.screenshotvault.R
import com.baris.screenshotvault.feature.lock.LocalLockController

/** Folders as albums. [onImportStarted] returns to the gallery, where progress is shown. */
@Composable
fun AlbumImportRoute(onBack: () -> Unit, onImportStarted: () -> Unit, viewModel: AlbumImportViewModel = hiltViewModel()) {
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val open by viewModel.open.collectAsStateWithLifecycle()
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

    val folder = open
    if (folder == null) {
        Column(Modifier.fillMaxSize()) {
            Header(stringResource(R.string.albums_title), onBack)
            Button(onClick = { choose(null) }, modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.albums_add_folder))
            }
            if (folders.isEmpty()) Text(stringResource(R.string.albums_empty), Modifier.padding(24.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                items(folders, key = { it.id }) { row ->
                    Card(
                        onClick = { viewModel.show(row.treeUri, row.id) },
                        enabled = row.accessible,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(row.name, style = MaterialTheme.typography.titleMedium)
                            val count = row.count
                            if (count != null) {
                                Text(pluralStringResource(R.plurals.albums_photo_count, count, count))
                            } else {
                                Text(stringResource(R.string.albums_access_lost), color = MaterialTheme.colorScheme.error)
                            }
                            Row {
                                if (count == null) TextButton(onClick = { choose(row.id) }) {
                                    Text(stringResource(R.string.albums_reconnect))
                                }
                                TextButton(onClick = { viewModel.remove(row.id) }) {
                                    Text(stringResource(R.string.albums_remove))
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        BackHandler(onBack = viewModel::close)
        FolderContent(folder, viewModel, onImportStarted)
    }
}

@Composable
private fun Header(title: String, onBack: () -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
        Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 8.dp))
    }
}

@Composable
private fun FolderContent(folder: OpenFolder, viewModel: AlbumImportViewModel, onImportStarted: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Header(folder.name, viewModel::close)
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.albums_include_subfolders), Modifier.weight(1f))
            Switch(folder.includeSubfolders, onCheckedChange = viewModel::includeSubfolders)
        }
        val message = when {
            folder.loading -> R.string.albums_scanning
            folder.error == FolderError.UNAVAILABLE -> R.string.error_folder_unavailable
            folder.error == FolderError.UNSUPPORTED -> R.string.error_folder_unsupported
            folder.images.isEmpty() -> R.string.albums_folder_empty
            else -> null
        }
        if (message != null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (folder.loading) CircularProgressIndicator()
                    Text(stringResource(message))
                }
            }
            return@Column
        }
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.albums_selected_count, folder.selected.size, folder.selected.size),
                Modifier.weight(1f).padding(start = 8.dp),
            )
            TextButton(onClick = viewModel::selectAll) { Text(stringResource(R.string.albums_select_all)) }
            TextButton(onClick = viewModel::clearSelection) { Text(stringResource(R.string.albums_clear_selection)) }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(folder.images, key = { it.uri }) { image ->
                val selected = image.uri in folder.selected
                Box(
                    Modifier.aspectRatio(3f / 4f)
                        .border(if (selected) 3.dp else 0.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                        .toggleable(value = selected, onValueChange = { viewModel.toggle(image.uri) }),
                ) {
                    // Decoded at the cell's size, and only while on screen.
                    AsyncImage(image.uri, image.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Checkbox(checked = selected, onCheckedChange = null, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Button(
                onClick = {
                    viewModel.importSelected()
                    onImportStarted()
                },
                enabled = folder.selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.albums_import_selected)) }
            OutlinedButton(
                onClick = {
                    viewModel.importAll()
                    onImportStarted()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.albums_import_all)) }
        }
    }
}
