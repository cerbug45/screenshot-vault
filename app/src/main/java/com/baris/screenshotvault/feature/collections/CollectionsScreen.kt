package com.baris.screenshotvault.feature.collections

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.repository.LibraryRepository
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.category.CategoryTiles
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.NumberFormat
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class Collections(val favorites: Int, val categories: Map<CatalogCategory, Int>)

@HiltViewModel
class CollectionsViewModel @Inject constructor(
    library: LibraryRepository,
    screenshots: ScreenshotRepository,
) : ViewModel() {
    /** Null until the database has answered. */
    val collections: StateFlow<Collections?> =
        combine(library.observeStats(), screenshots.observeCategoryCounts()) { stats, counts ->
            Collections(stats.favorites, counts)
        }
            .catch { emit(Collections(0, emptyMap())) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Every way the library is grouped, in one place: what the user marked, their folders and the categories. */
@Composable
fun CollectionsRoute(
    onFavorites: () -> Unit,
    onAlbums: () -> Unit,
    onReview: () -> Unit,
    onTags: () -> Unit,
    onSmart: () -> Unit,
    onStorage: () -> Unit,
    onVault: () -> Unit,
    onCategory: (CatalogCategory) -> Unit,
    viewModel: CollectionsViewModel = hiltViewModel(),
) {
    val collections by viewModel.collections.collectAsStateWithLifecycle()
    CollectionsScreen(collections, onFavorites, onAlbums, onReview, onTags, onSmart, onStorage, onVault, onCategory)
}

@Composable
internal fun CollectionsScreen(
    collections: Collections?,
    onFavorites: () -> Unit,
    onAlbums: () -> Unit,
    onReview: () -> Unit,
    onTags: () -> Unit,
    onSmart: () -> Unit,
    onStorage: () -> Unit,
    onVault: () -> Unit,
    onCategory: (CatalogCategory) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.nav_collections))
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp),
        ) {
            Group {
                GroupRow(
                    stringResource(R.string.nav_favorites),
                    Modifier.clickable(onClick = onFavorites),
                    icon = R.drawable.ic_favorite_border,
                ) {
                    if (collections != null) {
                        Text(
                            NumberFormat.getIntegerInstance().format(collections.favorites),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Chevron()
                }
                GroupRow(
                    stringResource(R.string.albums_title),
                    Modifier.clickable(onClick = onAlbums),
                    icon = R.drawable.ic_folder,
                ) { Chevron() }
                GroupRow(
                    stringResource(R.string.smart_title),
                    Modifier.clickable(onClick = onSmart),
                    icon = R.drawable.ic_smart,
                ) { Chevron() }
                GroupRow(
                    stringResource(R.string.tags_screen),
                    Modifier.clickable(onClick = onTags),
                    icon = R.drawable.ic_tag,
                ) { Chevron() }
                GroupRow(
                    stringResource(R.string.vault_title),
                    Modifier.clickable(onClick = onVault),
                    icon = R.drawable.ic_vault,
                ) { Chevron() }
                GroupRow(
                    stringResource(R.string.storage_title),
                    Modifier.clickable(onClick = onStorage),
                    icon = R.drawable.ic_storage,
                ) { Chevron() }
                GroupRow(
                    stringResource(R.string.review_title),
                    Modifier.clickable(onClick = onReview),
                    icon = R.drawable.ic_category,
                ) { Chevron() }
            }
            if (collections != null) {
                SectionTitle(stringResource(R.string.categories), Modifier.padding(vertical = 8.dp))
                // Those with something in them first; within both parts the order never changes.
                CategoryTiles(
                    CatalogCategory.sorted.map { it to (collections.categories[it] ?: 0) }.sortedBy { it.second == 0 },
                    onCategory,
                )
            }
        }
    }
}
