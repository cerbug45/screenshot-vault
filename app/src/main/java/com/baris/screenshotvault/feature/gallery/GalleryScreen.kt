package com.baris.screenshotvault.feature.gallery

import com.baris.screenshotvault.feature.category.label
import com.baris.screenshotvault.domain.model.Category
import androidx.compose.material3.AssistChip
import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.data.importing.ImportState
import com.baris.screenshotvault.domain.model.ImportError
import com.baris.screenshotvault.domain.model.SortOrder

@Composable
fun GalleryRoute(onOpen: (Long) -> Unit, onCategories: () -> Unit, viewModel: GalleryViewModel = hiltViewModel()) {
    val grid by viewModel.grid.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The system Photo Picker; on devices without it, the contract falls back to the file picker.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        viewModel.import(uris.map { it.toString() })
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Text(
                stringResource(R.string.nav_gallery),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(start = 24.dp, top = 24.dp, end = 24.dp),
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = !options.favoritesOnly,
                    onClick = { viewModel.showFavoritesOnly(false) },
                    label = { Text(stringResource(R.string.filter_all)) },
                )
                FilterChip(
                    selected = options.favoritesOnly,
                    onClick = { viewModel.showFavoritesOnly(true) },
                    label = { Text(stringResource(R.string.filter_favorites)) },
                )
                FilterChip(
                    selected = false,
                    onClick = viewModel::toggleSort,
                    label = {
                        Text(stringResource(if (options.sort == SortOrder.NEWEST) R.string.sort_newest else R.string.sort_oldest))
                    },
                )
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(onClick = onCategories, label = { Text(stringResource(R.string.categories)) })
                FilterChip(
                    selected = options.category == null,
                    onClick = { viewModel.showCategory(null) },
                    label = { Text(stringResource(R.string.all_categories)) },
                )
                Category.entries.forEach { category ->
                    FilterChip(
                        selected = options.category == category,
                        onClick = { viewModel.showCategory(category) },
                        label = { Text(stringResource(category.label)) },
                    )
                }
            }
            ImportBanner(importState, viewModel::dismissImport)
            GridStateContent(
                grid,
                emptyMessage = when {
                    options.category != null -> R.string.empty_category
                    options.favoritesOnly -> R.string.empty_favorites
                    else -> R.string.empty_gallery
                },
                onRetry = viewModel::retry,
                onOpen = onOpen,
            )
        }
        ExtendedFloatingActionButton(
            onClick = {
                try {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, R.string.picker_missing, Toast.LENGTH_LONG).show()
                }
            },
            icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.import_images)) },
            text = { Text(stringResource(R.string.import_images)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

@Composable
private fun ImportBanner(state: ImportState, onDismiss: () -> Unit) {
    if (state == ImportState.Idle) return
    Card(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
        Column(Modifier.padding(16.dp)) {
            when (state) {
                is ImportState.Running -> {
                    Text(stringResource(R.string.importing, state.done, state.total))
                    LinearProgressIndicator(
                        progress = { state.done.toFloat() / state.total },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
                is ImportState.Finished -> {
                    Text(pluralStringResource(R.plurals.imported, state.imported, state.imported))
                    if (state.duplicates > 0) {
                        Text(pluralStringResource(R.plurals.duplicates, state.duplicates, state.duplicates))
                    }
                    if (state.failures.isNotEmpty()) {
                        Text(
                            pluralStringResource(R.plurals.failed, state.failures.size, state.failures.size),
                            color = MaterialTheme.colorScheme.error,
                        )
                        state.failures.take(3).forEach { failure ->
                            val reason = stringResource(
                                when (failure.error) {
                                    ImportError.INACCESSIBLE -> R.string.error_inaccessible
                                    ImportError.UNSUPPORTED_TYPE -> R.string.error_type
                                    ImportError.CORRUPT -> R.string.error_corrupt
                                    ImportError.NO_SPACE -> R.string.error_space
                                    ImportError.UNKNOWN -> R.string.error_unknown
                                },
                            )
                            Text(
                                listOfNotNull(failure.name, reason).joinToString(": "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                ImportState.Interrupted -> Text(stringResource(R.string.import_interrupted))
                ImportState.Idle -> Unit
            }
            if (state !is ImportState.Running) {
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.dismiss))
                }
            }
        }
    }
}
