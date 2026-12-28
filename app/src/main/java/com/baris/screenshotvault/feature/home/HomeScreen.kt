package com.baris.screenshotvault.feature.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import com.baris.screenshotvault.core.designsystem.premiumBorder
import com.baris.screenshotvault.feature.premium.AdBanner
import com.baris.screenshotvault.data.importing.ImportState
import com.baris.screenshotvault.feature.gallery.HeldList
import androidx.compose.runtime.remember
import com.baris.screenshotvault.feature.category.CategoryCard
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.core.designsystem.Chevron
import coil3.compose.AsyncImage
import androidx.annotation.DrawableRes
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import com.baris.screenshotvault.feature.collections.Tool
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.IconBadge
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.feature.gallery.ImportBanner
import com.baris.screenshotvault.feature.gallery.rememberImagePicker
import java.text.NumberFormat

private const val HERO_IMAGES = 6
const val TAG_HOME = "home"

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
    val onStatistics: () -> Unit,
    val onBackup: () -> Unit,
)

@Composable
fun HomeRoute(actions: HomeActions, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val importState by viewModel.imports.state.collectAsStateWithLifecycle()
    val pick = rememberImagePicker { viewModel.imports.import(it) }
    HomeScreen(state, actions, onImport = pick, importing = importState is ImportState.Running || importState is ImportState.Paused, glance = { Glance(actions.onTool) }) {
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
    importing: Boolean = false,
    glance: @Composable () -> Unit = {},
    importStatus: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().testTag(TAG_HOME).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Header(actions.onSearch, actions.onSettings)
        importStatus()
        if (state == null) return@Column // Only for a moment, so nothing is drawn that would then jump.
        if (state.stats.total == 0) Welcome(onImport, actions.onAlbums) else Hero(state.recent, importing, actions)
        Row(
            Modifier.padding(start = ScreenEdge, top = 12.dp, end = ScreenEdge).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val each = Modifier.weight(1f).fillMaxHeight()
            Stat(R.drawable.ic_gallery, state.stats.total, stringResource(R.string.home_photos), actions.onGallery, each)
            Stat(R.drawable.ic_assistant, state.analysed, stringResource(R.string.home_analysed), actions.onStatistics, each)
        }
        BackupCard(actions.onBackup)
        AdBanner(Modifier.padding(start = ScreenEdge, top = 20.dp, end = ScreenEdge))
        SectionTitle(
            stringResource(R.string.home_albums),
            Modifier.padding(start = ScreenEdge, top = 20.dp, end = 8.dp),
            action = stringResource(R.string.see_all),
            onAction = actions.onCollections,
        )
        val albums = state.categories.ifEmpty { CatalogCategory.sorted.take(6).map { it to 0 } }
        LazyRow(contentPadding = PaddingValues(horizontal = ScreenEdge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(albums, key = { it.first.id }) { (category, count) ->
                CategoryCard(category, count, actions.onCategory, Modifier.width(112.dp))
            }
        }
        if (state.stats.total > 0) glance()
    }
}

@Composable
private fun Header(onSearch: () -> Unit, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(44.dp).clip(MaterialTheme.shapes.small)
                .background(Brush.linearGradient(listOf(Color(0xFF221A55), Color(0xFF6A35F0)))),
            Alignment.Center,
        ) { Icon(painterResource(R.drawable.ic_vault), contentDescription = null, tint = Color.White) }
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        FilledTonalIconButton(onSearch, Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_search), stringResource(R.string.home_search_hint))
        }
        FilledTonalIconButton(onSettings, Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
        }
    }
}

/** The newest images, one at a time. */
@Composable
private fun Hero(recent: List<Screenshot>, importing: Boolean, actions: HomeActions) {
    val held = remember { HeldList<Screenshot>() }
    val shown = held.update(recent, importing, Unit, HERO_IMAGES).take(HERO_IMAGES)
    if (shown.isEmpty()) return
    val pager = rememberPagerState { shown.size }
    Box(
        Modifier.padding(horizontal = ScreenEdge).fillMaxWidth().aspectRatio(1.65f).clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { shown[it].id }) { page ->
            val item = shown[page]
            AsyncImage(
                model = item.uri, contentDescription = item.displayName, contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize().clickable { actions.onOpen(item.id) },
            )
        }
        Surface(
            onClick = { actions.onTool(Tool.ASSISTANT) }, shape = CircleShape, color = Color.Black.copy(alpha = 0.6f),
            contentColor = Color.White, modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_assistant), contentDescription = null, Modifier.size(18.dp))
                Text(stringResource(R.string.assistant_title), style = MaterialTheme.typography.labelLarge)
            }
        }
        Text(
            "${(pager.currentPage + 1).coerceAtMost(shown.size)}/${shown.size}",
            color = Color.White, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)
                .background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun BackupCard(onClick: () -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val colors = if (dark) listOf(Color(0xFF2E1E72), Color(0xFF7C4DFF)) else listOf(Color(0xFFF3E3D6), Color(0xFFE4CFB6))
    val content = if (dark) Color.White else Color(0xFF1C1710)
    Surface(
        onClick, Modifier.padding(start = ScreenEdge, top = 12.dp, end = ScreenEdge).fillMaxWidth(),
        shape = MaterialTheme.shapes.medium, color = Color.Transparent, contentColor = content,
        border = premiumBorder(), shadowElevation = 6.dp,
    ) {
        Row(
            Modifier.background(Brush.linearGradient(colors)).drawBehind {
                // Two soft waves of light across the right half.
                val light = Color.White.copy(alpha = if (dark) 0.12f else 0.30f)
                drawCircle(light, size.width * 0.36f, Offset(size.width * 0.98f, size.height * 1.7f))
                drawCircle(light, size.width * 0.27f, Offset(size.width * 1.02f, size.height * 1.35f))
            }.padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Icon(painterResource(R.drawable.ic_backup), contentDescription = null, Modifier.size(32.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.home_backup_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.home_backup_subtitle), style = MaterialTheme.typography.bodyMedium)
            }
            Chevron()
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
private fun Stat(@DrawableRes icon: Int, value: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick, modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = premiumBorder(), shadowElevation = 3.dp,
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(NumberFormat.getIntegerInstance().format(value), style = MaterialTheme.typography.headlineSmall)
                Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Chevron()
        }
    }
}
