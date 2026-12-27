package com.baris.screenshotvault.feature.storage

import android.text.format.Formatter
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.OrganizerDao
import com.baris.screenshotvault.core.database.STORAGE_COPY
import com.baris.screenshotvault.core.database.StoredRow
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.ChoiceChip
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.FactRow
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.designsystem.shown
import com.baris.screenshotvault.core.vision.Likeness
import com.baris.screenshotvault.core.vision.SimilarGroup
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.vision.StorageAnalyzer
import com.baris.screenshotvault.data.vision.StorageReport
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.gallery.ScreenshotThumbnail
import com.baris.screenshotvault.feature.gallery.Selection
import com.baris.screenshotvault.feature.gallery.SelectionHeader
import com.baris.screenshotvault.feature.gallery.rememberSelection
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the storage screen offers to look through. The name is part of the route. */
enum class Cleanup(@StringRes val label: Int, @DrawableRes val icon: Int) {
    COPIES(R.string.cleanup_copies, R.drawable.ic_copies),
    SIMILAR(R.string.cleanup_similar, R.drawable.ic_similar),
    LARGE(R.string.cleanup_large, R.drawable.ic_large),
    OLD(R.string.cleanup_old, R.drawable.ic_old),
    LOW(R.string.cleanup_low, R.drawable.ic_blur);

    fun groups(report: StorageReport): List<SimilarGroup> = when (this) {
        COPIES -> report.copies
        SIMILAR -> report.similar
        else -> emptyList()
    }

    fun images(report: StorageReport): List<StoredRow> = when (this) {
        COPIES, SIMILAR -> groups(report).flatMap { it.images }
        LARGE -> report.large
        OLD -> report.old
        LOW -> report.low
    }
}

@HiltViewModel
class StorageViewModel @Inject constructor(analyzer: StorageAnalyzer) : ViewModel() {
    val report: StateFlow<StorageReport?> = analyzer.report
}

@Composable
fun StorageRoute(onBack: () -> Unit, onCleanup: (Cleanup) -> Unit, viewModel: StorageViewModel = hiltViewModel()) {
    val report by viewModel.report.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatFileSize(context, bytes)
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.storage_title), onBack)
        val current = report ?: return@Column Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.storage_total), style = MaterialTheme.typography.bodyMedium)
                    Text(size(current.bytes), style = MaterialTheme.typography.headlineMedium)
                    Text(pluralStringResource(R.plurals.images_count, current.images, current.images), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Group {
                FactRow(stringResource(R.string.storage_savings), size(current.savings))
                FactRow(stringResource(R.string.storage_own), size(current.ownBytes))
            }
            if (current.waiting > 0) {
                Text(
                    pluralStringResource(R.plurals.storage_waiting, current.waiting, current.waiting),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SectionTitle(stringResource(R.string.storage_suggestions))
            Group {
                Cleanup.entries.forEach { kind ->
                    val images = kind.images(current)
                    val groups = kind.groups(current)
                    val count = if (groups.isEmpty()) images.size else images.size - groups.size
                    val bytes = if (groups.isEmpty()) images.sumOf { it.fileSize } else groups.sumOf { it.savings }
                    GroupRow(
                        stringResource(kind.label), Modifier.clickable { onCleanup(kind) }, kind.icon,
                        pluralStringResource(R.plurals.cleanup_selected, count, count, size(bytes)),
                    ) { Chevron() }
                }
            }
            Text(stringResource(R.string.storage_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** [originals] are those chosen ones whose file on the device could be deleted as well. */
data class CleanupState(val groups: List<SimilarGroup>, val images: List<StoredRow>, val screenshots: Map<Long, Screenshot>)

data class CleanupResult(val removed: Int, val failed: Int)

@HiltViewModel
class CleanupViewModel @Inject constructor(
    saved: SavedStateHandle,
    analyzer: StorageAnalyzer,
    private val repository: ScreenshotRepository,
    private val store: ImageStore,
    private val organizer: OrganizerDao,
) : ViewModel() {
    val kind = Cleanup.entries.firstOrNull { it.name == saved.get<String>("kind") } ?: Cleanup.COPIES

    /** Null while working. */
    val state: StateFlow<CleanupState?> = combine(
        analyzer.report, repository.observeByIds(analyzer.report.map { report -> report?.let(kind::images).orEmpty().take(MOST).map { it.id } }),
    ) { report, screenshots ->
        report?.let {
            val byId = screenshots.associateBy { image -> image.id }
            CleanupState(
                kind.groups(it).filter { group -> group.images.all { image -> image.id in byId } }, kind.images(it).filter { image -> image.id in byId }, byId,
            )
        }
    }
        .catch { emit(CleanupState(emptyList(), emptyList(), emptyMap())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val mutableDeletable = MutableStateFlow<Set<Long>>(emptySet())
    val deletable = mutableDeletable.asStateFlow()

    private val mutableResult = MutableStateFlow<CleanupResult?>(null)
    val result = mutableResult.asStateFlow()

    fun resultShown() { mutableResult.value = null }

    /** Finds out for which of them the original could go too. */
    fun prepare(chosen: List<StoredRow>) {
        viewModelScope.launch { mutableDeletable.value = chosen.filter { store.canDeleteOriginal(it.uri) }.map { it.id }.toSet() }
    }

    fun dismiss(group: SimilarGroup) {
        viewModelScope.launch {
            try {
                organizer.dismiss(group.key)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The group simply stays in the list.
            }
        }
    }

    /** An image whose original could not be deleted although that was asked for stays in the app as well. */
    fun remove(chosen: List<StoredRow>, withOriginals: Boolean) {
        viewModelScope.launch {
            var removed = 0
            var failed = 0
            chosen.forEach { row ->
                try {
                    if (withOriginals && store.canDeleteOriginal(row.uri) && !store.deleteOriginal(row.uri)) failed++
                    else {
                        repository.delete(row.id)
                        removed++
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed++
                }
            }
            mutableResult.value = CleanupResult(removed, failed)
        }
    }

    private companion object {
        /** More than anyone looks through in one go. */
        const val MOST = 20_000
    }
}

@Composable
fun CleanupRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, onCompare: (List<Long>) -> Unit, viewModel: CleanupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val result by viewModel.result.collectAsStateWithLifecycle()
    val deletable by viewModel.deletable.collectAsStateWithLifecycle()
    val selection = rememberSelection()
    var asking by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(result) {
        val done = result ?: return@LaunchedEffect
        val lines = listOfNotNull(
            if (done.removed > 0) context.resources.getQuantityString(R.plurals.cleanup_done, done.removed, done.removed) else null,
            if (done.failed > 0) context.resources.getQuantityString(R.plurals.cleanup_failed, done.failed, done.failed) else null,
        )
        Toast.makeText(context, lines.joinToString("\n"), Toast.LENGTH_LONG).show()
        viewModel.resultShown()
    }
    val current = state
    val chosen = current?.images.orEmpty().filter { it.id in selection.ids }
    Column(Modifier.fillMaxSize()) {
        if (selection.active) SelectionHeader(selection) else ScreenHeader(stringResource(viewModel.kind.label), onBack)
        if (current != null && current.images.isNotEmpty()) {
            val all = current.images.map { it.id }.toSet()
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
                TextButton({ if (selection.ids.containsAll(all)) selection.clear() else selection.selectAll(all) }) {
                    Text(stringResource(if (selection.ids.containsAll(all)) R.string.select_none else R.string.select_all))
                }
                // With copies, keeping the best of each group is the safe way.
                if (current.groups.isNotEmpty()) {
                    TextButton({ selection.selectAll(current.groups.flatMap { group -> group.images.drop(1).map { it.id } }) }) {
                        Text(stringResource(R.string.select_all_but_best))
                    }
                }
            }
        }
        Box(Modifier.weight(1f)) {
            when {
                current == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                current.images.isEmpty() -> EmptyState(R.drawable.ic_check, stringResource(R.string.storage_empty))
                current.groups.isNotEmpty() -> LazyColumn(
                    contentPadding = PaddingValues(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(current.groups, key = { it.key }) { group ->
                        GroupCard(group, current.screenshots, selection, { onCompare(group.images.map { it.id }) }) { viewModel.dismiss(group) }
                    }
                }
                else -> LazyVerticalGrid(
                    GridCells.Adaptive(108.dp), contentPadding = PaddingValues(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(current.images, key = { it.id }) { row ->
                        Column {
                            ScreenshotThumbnail(
                                current.screenshots.getValue(row.id), if (selection.active) selection::toggle else onOpen,
                                Modifier.fillMaxWidth().aspectRatio(3f / 4f), row.id in selection.ids, selection::toggle,
                            )
                            Text(
                                if (viewModel.kind == Cleanup.OLD) day(row) else size(row.fileSize),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (chosen.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        pluralStringResource(R.plurals.cleanup_selected, chosen.size, chosen.size, size(chosen.sumOf { it.fileSize })),
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    )
                    Button({ viewModel.prepare(chosen); asking = true }) { Text(stringResource(R.string.delete_confirm)) }
                }
            }
        }
    }
    if (asking && chosen.isNotEmpty()) {
        RemoveDialog(chosen, deletable, { asking = false }) { withOriginals ->
            asking = false
            viewModel.remove(chosen, withOriginals)
            selection.clear()
        }
    }
}

@Composable
private fun size(bytes: Long): String = Formatter.formatFileSize(LocalContext.current, bytes)

private fun day(row: StoredRow) = Instant.ofEpochMilli(row.date).atZone(ZoneId.systemDefault()).toLocalDate().shown()

/** Says exactly what goes and what that frees. Deleting originals has to be chosen each time. */
@Composable
private fun RemoveDialog(chosen: List<StoredRow>, deletable: Set<Long>, onDismiss: () -> Unit, onRemove: (Boolean) -> Unit) {
    var originals by remember { mutableStateOf(false) }
    val own = chosen.filter { it.storageType == STORAGE_COPY }.sumOf { it.fileSize }
    val frees = own + if (originals) chosen.filter { it.id in deletable }.sumOf { it.fileSize } else 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.selection_delete_title, chosen.size, chosen.size)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!originals) Text(stringResource(R.string.delete_message))
                if (deletable.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).toggleable(originals, role = Role.Checkbox) { originals = it }.padding(vertical = 8.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        Checkbox(originals, null)
                        Text(pluralStringResource(R.plurals.cleanup_originals, deletable.size, deletable.size))
                    }
                }
                if (originals) Text(stringResource(R.string.cleanup_originals_warning), color = MaterialTheme.colorScheme.error)
                Text(if (frees > 0) stringResource(R.string.cleanup_frees, size(frees)) else stringResource(R.string.cleanup_frees_nothing))
            }
        },
        confirmButton = { TextButton({ onRemove(originals) }) { Text(stringResource(if (originals) R.string.delete else R.string.delete_confirm)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@get:StringRes
private val Likeness.label: Int
    get() = when (this) {
        Likeness.COPY -> R.string.cleanup_copy
        Likeness.CROP -> R.string.cleanup_crop
        Likeness.SIMILAR -> R.string.cleanup_alike
    }

@Composable
private fun GroupCard(group: SimilarGroup, screenshots: Map<Long, Screenshot>, selection: Selection, onCompare: () -> Unit, onDismiss: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), Arrangement.spacedBy(12.dp)) {
                group.images.forEachIndexed { index, row ->
                    Column(Modifier.width(108.dp), Arrangement.spacedBy(2.dp)) {
                        ScreenshotThumbnail(
                            screenshots.getValue(row.id), selection::toggle, Modifier.fillMaxWidth().aspectRatio(3f / 4f), row.id in selection.ids, selection::toggle,
                        )
                        Text(
                            stringResource(if (index == 0) R.string.cleanup_best else group.likeness[index - 1].label),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (index == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "${row.width} × ${row.height}\n${size(row.fileSize)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
                TextButton({ group.images.drop(1).filter { it.id !in selection.ids }.forEach { selection.toggle(it.id) } }) {
                    Text(stringResource(R.string.cleanup_select_others))
                }
                TextButton(onCompare) { Text(stringResource(R.string.cleanup_compare)) }
                TextButton(onDismiss) { Text(stringResource(R.string.cleanup_not_same)) }
            }
        }
    }
}

@HiltViewModel
class CompareViewModel @Inject constructor(saved: SavedStateHandle, analyzer: StorageAnalyzer, repository: ScreenshotRepository) : ViewModel() {
    private val ids = saved.get<String>("ids").orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    /** In the order they were given, with what is known about their quality. */
    val images: StateFlow<List<Pair<Screenshot, StoredRow?>>> = combine(
        repository.observeByIds(MutableStateFlow(ids)), analyzer.report,
    ) { found, report ->
        val rows = report?.let { it.copies + it.similar }.orEmpty().flatMap { it.images }.associateBy { it.id }
        found.sortedBy { ids.indexOf(it.id) }.map { it to rows[it.id] }
    }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

/** Two images side by side that zoom and move together. */
@Composable
fun CompareRoute(onBack: () -> Unit, viewModel: CompareViewModel = hiltViewModel()) {
    val images by viewModel.images.collectAsStateWithLifecycle()
    var other by rememberSaveable { mutableStateOf(1) }
    var zoom by remember { mutableStateOf(1f) }
    var move by remember { mutableStateOf(Offset.Zero) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.cleanup_compare), onBack)
        if (images.size < 2) return@Column
        val shown = listOf(images[0], images[other.coerceIn(1, images.lastIndex)])
        if (images.size > 2) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = ScreenEdge), Arrangement.spacedBy(8.dp)) {
                (1..images.lastIndex).forEach { index -> ChoiceChip(index == other, { other = index }, "1 – ${index + 1}") }
            }
        }
        Row(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp).pointerInput(Unit) {
                detectTransformGestures { _, pan, change, _ ->
                    zoom = (zoom * change).coerceIn(1f, 8f)
                    val limit = Offset(size.width / 4f * (zoom - 1), size.height / 2f * (zoom - 1))
                    val next = move + pan
                    move = Offset(next.x.coerceIn(-limit.x, limit.x), next.y.coerceIn(-limit.y, limit.y))
                }
            },
            Arrangement.spacedBy(8.dp),
        ) {
            shown.forEach { (screenshot, _) ->
                Box(Modifier.weight(1f).clipToBounds(), Alignment.Center) {
                    AsyncImage(
                        screenshot.uri, screenshot.displayName, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = move.x
                            translationY = move.y
                        },
                    )
                }
            }
        }
        Text(
            stringResource(R.string.compare_hint), Modifier.padding(horizontal = ScreenEdge, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth().padding(start = ScreenEdge, end = ScreenEdge, bottom = 16.dp), Arrangement.spacedBy(16.dp)) {
            shown.forEach { (screenshot, row) ->
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                    Quality(R.string.compare_resolution, "${screenshot.width} × ${screenshot.height}")
                    Quality(R.string.compare_size, size(screenshot.fileSize))
                    row?.sharpness?.let { Quality(R.string.compare_sharpness, "%.0f".format(it)) }
                }
            }
        }
    }
}

@Composable
private fun Quality(@StringRes name: Int, value: String) {
    Column {
        Text(stringResource(name), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
