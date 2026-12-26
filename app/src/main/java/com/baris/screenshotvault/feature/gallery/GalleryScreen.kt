package com.baris.screenshotvault.feature.gallery

import com.baris.screenshotvault.feature.category.label
import com.baris.screenshotvault.domain.model.CatalogCategory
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
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.feature.lock.LocalLockController

@Composable
fun GalleryRoute(
    onOpen: (Long) -> Unit,
    onCategories: () -> Unit,
    onAlbums: () -> Unit,
    viewModel: GalleryViewModel = hiltViewModel(),
) {
    val grid by viewModel.grid.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lock = LocalLockController.current.appLock
    // The system Photo Picker; on devices without it, the contract falls back to the file picker.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        lock.whenUnlocked { viewModel.import(uris.map { it.toString() }) }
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
                AssistChip(onClick = onAlbums, label = { Text(stringResource(R.string.albums_title)) })
                AssistChip(onClick = onCategories, label = { Text(stringResource(R.string.categories)) })
                FilterChip(
                    selected = options.category == null,
                    onClick = { viewModel.showCategory(null) },
                    label = { Text(stringResource(R.string.all_categories)) },
                )
                CatalogCategory.sorted.forEach { category ->
                    FilterChip(
                        selected = options.category == category,
                        onClick = { viewModel.showCategory(category) },
                        label = { Text(stringResource(category.label)) },
                    )
                }
            }
            ImportBanner(
                importState,
                onCancel = viewModel::cancelImport,
                onResume = viewModel::resumeImport,
                onRetry = viewModel::retryImport,
                onDismiss = viewModel::dismissImport,
            )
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
