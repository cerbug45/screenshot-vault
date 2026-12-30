package com.baris.screenshotvault.feature.storage

import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.OrganizerDao
import com.baris.screenshotvault.core.database.StoredRow
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.ChoiceChip
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.designsystem.shown
import com.baris.screenshotvault.core.vision.Likeness
import com.baris.screenshotvault.core.vision.SimilarGroup
import com.baris.screenshotvault.data.vision.StorageAnalyzer
import com.baris.screenshotvault.data.vision.StorageReport
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.category.icon
import com.baris.screenshotvault.feature.category.label
import com.baris.screenshotvault.feature.gallery.ScreenshotThumbnail
import com.baris.screenshotvault.feature.gallery.Selection
import com.baris.screenshotvault.feature.gallery.SelectionHeader
import com.baris.screenshotvault.feature.gallery.rememberSelection
import com.baris.screenshotvault.feature.remove.RemoveDialogs
import com.baris.screenshotvault.feature.remove.RemoveViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the storage screen offers to look through. The name is part of the route. */
enum class Cleanup(@StringRes val label: Int, @StringRes val text: Int, @DrawableRes val icon: Int) {
    /** Copies that are safe to remove, all marked from the start. */
    QUICK(R.string.cleanup_quick, R.string.cleanup_quick_text, R.drawable.ic_check),
    COPIES(R.string.cleanup_copies, R.string.cleanup_copies_text, R.drawable.ic_copies),
    SIMILAR(R.string.cleanup_similar, R.string.cleanup_similar_text, R.drawable.ic_similar),
    PAST(R.string.cleanup_past, R.string.cleanup_past_text, R.drawable.ic_trip),
    CLOUD(R.string.cleanup_cloud, R.string.cleanup_cloud_text, R.drawable.ic_cloud),
    LARGE(R.string.cleanup_large, R.string.cleanup_large_text, R.drawable.ic_large),
    OLD(R.string.cleanup_old, R.string.cleanup_old_text, R.drawable.ic_old),
    LOW(R.string.cleanup_low, R.string.cleanup_low_text, R.drawable.ic_blur),

    /** All images of one category, the largest first. */
    CATEGORY(R.string.category_title, R.string.category_title, R.drawable.ic_category);

    fun groups(report: StorageReport): List<SimilarGroup> = when (this) {
        COPIES -> report.copies
        SIMILAR -> report.similar
        else -> emptyList()
    }

    fun images(report: StorageReport, category: Long? = null): List<StoredRow> = when (this) {
        QUICK -> report.sure
        COPIES, SIMILAR -> groups(report).flatMap { it.images }
        PAST -> report.past
        CLOUD -> report.inCloud
        LARGE -> report.large
        OLD -> report.old
        LOW -> report.low
        CATEGORY -> report.rows.filter { it.categoryId == category }.sortedByDescending { it.fileSize }
    }

    /** What would go: of each group, all but the best. */
    fun extras(report: StorageReport): List<StoredRow> = if (this == COPIES || this == SIMILAR) groups(report).flatMap { it.images.drop(1) } else images(report)
}

@HiltViewModel
class StorageViewModel @Inject constructor(analyzer: StorageAnalyzer) : ViewModel() {
    val report: StateFlow<StorageReport?> = analyzer.report
}

@Composable
fun StorageRoute(onCleanup: (Cleanup, Long?) -> Unit, onSort: () -> Unit, viewModel: StorageViewModel = hiltViewModel()) {
    val report by viewModel.report.collectAsStateWithLifecycle()
    var allCategories by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.storage_title))
        val current = report ?: return@Column Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Overview(current)
            QuickCard(current) { onCleanup(Cleanup.QUICK, null) }
            SectionTitle(stringResource(R.string.storage_suggestions))
            Group {
                GroupRow(stringResource(R.string.sort_title), Modifier.clickable(onClick = onSort), R.drawable.ic_similar, stringResource(R.string.sort_text)) { Chevron() }
                (Cleanup.entries - Cleanup.QUICK - Cleanup.CATEGORY).forEach { kind ->
                    val extras = kind.extras(current)
                    // Nothing to say about the cloud to someone who does not use it.
                    if (kind == Cleanup.CLOUD && extras.isEmpty()) return@forEach
                    GroupRow(
                        stringResource(kind.label), Modifier.clickable { onCleanup(kind, null) }, kind.icon,
                        if (extras.isEmpty()) stringResource(R.string.storage_nothing)
                        else pluralStringResource(R.plurals.cleanup_selected, extras.size, extras.size, size(current.frees(extras))),
                    ) { Chevron() }
                }
            }
            if (current.categories.isNotEmpty()) {
                SectionTitle(stringResource(R.string.storage_categories))
                val shown = if (allCategories) current.categories else current.categories.take(FEW_CATEGORIES)
                val most = current.categories.first().bytes.coerceAtLeast(1)
                Group {
                    shown.forEach { part ->
                        val category = CatalogCategory.fromId(part.categoryId)
                        CategoryRoom(
                            stringResource(category?.label ?: R.string.category_none), category?.icon ?: R.drawable.ic_category,
                            pluralStringResource(R.plurals.cleanup_selected, part.images, part.images, size(part.bytes)), part.bytes / most.toFloat(),
                        ) { onCleanup(Cleanup.CATEGORY, part.categoryId) }
                    }
                }
                if (current.categories.size > FEW_CATEGORIES) {
                    TextButton({ allCategories = !allCategories }) { Text(stringResource(if (allCategories) R.string.show_less else R.string.show_all)) }
                }
            }
            Text(stringResource(R.string.storage_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val FEW_CATEGORIES = 5

/** How full the phone is, and how much of that these images are. */
@Composable
private fun Overview(report: StorageReport) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.storage_total), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Text(size(report.bytes), style = MaterialTheme.typography.headlineMedium)
            Text(pluralStringResource(R.plurals.images_count, report.images, report.images), style = MaterialTheme.typography.bodyMedium)
            report.room?.takeIf { it.total > 0 }?.let { room ->
                val used = (room.total - room.free).coerceAtLeast(0)
                // Images that are only in a cloud take up nothing here, so they are not part of the bar.
                val here = report.frees(report.rows).coerceAtMost(used)
                Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(colors.surfaceContainerHighest)) {
                    if (here > 0) Box(Modifier.fillMaxHeight().weight(here.toFloat().coerceAtLeast(room.total * 0.01f)).background(colors.primary))
                    if (used > here) Box(Modifier.fillMaxHeight().weight((used - here).toFloat()).background(colors.outline))
                    if (room.free > 0) Spacer(Modifier.weight(room.free.toFloat()))
                }
                Text(stringResource(R.string.storage_room, size(room.free), size(room.total)), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (report.ownBytes > 0) Text(stringResource(R.string.storage_own_text, size(report.ownBytes)), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

/** The one thing most people come for: what can go without thinking about it. */
@Composable
private fun QuickCard(report: StorageReport, onClean: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.storage_savings), style = MaterialTheme.typography.bodyMedium)
            Text(size(report.frees(report.sure)), style = MaterialTheme.typography.headlineMedium)
            Text(
                when {
                    report.sure.isNotEmpty() -> pluralStringResource(R.plurals.storage_sure, report.sure.size, report.sure.size)
                    report.isComparing || report.waiting > 0 -> stringResource(R.string.storage_comparing)
                    report.suggested.isNotEmpty() -> stringResource(R.string.storage_no_sure)
                    else -> stringResource(R.string.storage_empty)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (report.isComparing || report.waiting > 0) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                if (report.waiting > 0) Text(pluralStringResource(R.plurals.storage_waiting, report.waiting, report.waiting), style = MaterialTheme.typography.bodySmall)
            }
            val all = report.suggested
            if (all.isNotEmpty()) Text(stringResource(R.string.storage_most, size(report.frees(all))), style = MaterialTheme.typography.bodySmall)
            if (report.sure.isNotEmpty()) Button(onClean, Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(stringResource(R.string.cleanup_quick)) }
        }
    }
}

@Composable
private fun CategoryRoom(name: String, @DrawableRes icon: Int, text: String, share: Float, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick)) {
        GroupRow(name, icon = icon, text = text) { Chevron() }
        LinearProgressIndicator({ share }, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp))
    }
}

data class CleanupState(val report: StorageReport, val groups: List<SimilarGroup>, val images: List<StoredRow>, val screenshots: Map<Long, Screenshot>)

@HiltViewModel
class CleanupViewModel @Inject constructor(
    saved: SavedStateHandle,
    analyzer: StorageAnalyzer,
    repository: ScreenshotRepository,
    private val organizer: OrganizerDao,
) : ViewModel() {
    val kind = Cleanup.entries.firstOrNull { it.name == saved.get<String>("kind") } ?: Cleanup.COPIES

    /** Null for images without one. */
    val category: CatalogCategory? = CatalogCategory.fromId(saved.get<String>("category")?.toLongOrNull())

    /** Null while working. */
    val state: StateFlow<CleanupState?> = combine(
        analyzer.report, repository.observeByIds(analyzer.report.map { report -> report?.let { kind.images(it, category?.id) }.orEmpty().take(MOST).map { it.id } }),
    ) { report, screenshots ->
        report?.let {
            val byId = screenshots.associateBy { image -> image.id }
            CleanupState(
                it, kind.groups(it).filter { group -> group.images.all { image -> image.id in byId } }, kind.images(it, category?.id).filter { image -> image.id in byId }, byId,
            )
        }
    }
        .catch { emit(CleanupState(StorageReport(), emptyList(), emptyList(), emptyMap())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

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

    private companion object {
        /** More than anyone looks through in one go. */
        const val MOST = 20_000
    }
}

@Composable
fun CleanupRoute(
    onBack: () -> Unit, onOpen: (Long) -> Unit, onCompare: (List<Long>) -> Unit,
    viewModel: CleanupViewModel = hiltViewModel(), removing: RemoveViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selection = rememberSelection()
    var isMarked by rememberSaveable { mutableStateOf(false) }
    RemoveDialogs(removing, fromPhone = true) { selection.clear() }
    val current = state
    LaunchedEffect(current != null) {
        // Once: what the user has taken out stays out.
        if (viewModel.kind != Cleanup.QUICK || current == null || isMarked) return@LaunchedEffect
        selection.selectAll(current.images.map { it.id })
        isMarked = true
    }
    val chosen = current?.images.orEmpty().filter { it.id in selection.ids }
    Column(Modifier.fillMaxSize()) {
        val title = if (viewModel.kind == Cleanup.CATEGORY) viewModel.category?.label ?: R.string.category_none else viewModel.kind.label
        if (selection.active) SelectionHeader(selection) else ScreenHeader(stringResource(title), onBack)
        if (current != null && current.images.isNotEmpty()) {
            if (viewModel.kind != Cleanup.CATEGORY) {
                Text(
                    stringResource(viewModel.kind.text), Modifier.padding(horizontal = ScreenEdge),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val all = current.images.map { it.id }.toSet()
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
                // With copies, keeping the best of each group is the safe way, so that comes first.
                if (current.groups.isNotEmpty()) {
                    TextButton({ selection.selectAll(current.groups.flatMap { group -> group.images.drop(1).map { it.id } }) }) {
                        Text(stringResource(R.string.select_all_but_best))
                    }
                }
                TextButton({ if (selection.ids.containsAll(all)) selection.clear() else selection.selectAll(all) }) {
                    Text(stringResource(if (selection.ids.containsAll(all)) R.string.select_none else R.string.select_all))
                }
            }
        }
        Box(Modifier.weight(1f)) {
            when {
                current == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                current.images.isEmpty() -> EmptyState(R.drawable.ic_check, stringResource(if (current.report.isComparing) R.string.storage_comparing else R.string.storage_empty))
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
                                when (viewModel.kind) {
                                    Cleanup.OLD -> day(row)
                                    Cleanup.PAST -> row.docDay?.let { LocalDate.ofEpochDay(it).shown() } ?: day(row)
                                    else -> size(row.fileSize)
                                },
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (chosen.isNotEmpty() && current != null) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        pluralStringResource(R.plurals.cleanup_selected, chosen.size, chosen.size, size(current.report.frees(chosen))),
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    )
                    Button({ removing.ask(chosen.map { it.id }) }) { Text(stringResource(R.string.delete)) }
                }
            }
        }
    }
}

/** Images one after the other, the ones most worth deleting first. Null while working. */
@HiltViewModel
class SortViewModel @Inject constructor(analyzer: StorageAnalyzer, repository: ScreenshotRepository) : ViewModel() {
    val report: StateFlow<StorageReport?> = analyzer.report

    /** Taken once, so that the pile does not change under the user's fingers. */
    val pile: StateFlow<List<Screenshot>?> = flow {
        val report = analyzer.report.filterNotNull().first()
        val suggested = report.suggested.map { it.id }
        val rest = report.rows.filter { !it.isFavorite }.sortedByDescending { it.fileSize }.map { it.id }
        val order = (suggested + rest).distinct().take(MOST)
        val byId = repository.observeByIds(MutableStateFlow(order)).first().associateBy { it.id }
        emit(order.mapNotNull(byId::get))
    }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    private companion object {
        const val MOST = 500
    }
}

/** One image at a time: to the left it goes, to the right it stays. Nothing is deleted before the end, and then only after a question. */
@Composable
fun SortRoute(onBack: () -> Unit, viewModel: SortViewModel = hiltViewModel(), removing: RemoveViewModel = hiltViewModel()) {
    val pile by viewModel.pile.collectAsStateWithLifecycle()
    val report by viewModel.report.collectAsStateWithLifecycle()
    var at by rememberSaveable { mutableStateOf(0) }
    val going = rememberSaveable(saver = Saver<SnapshotStateList<Long>, LongArray>({ it.toLongArray() }, { it.toList().toMutableStateList() })) { mutableStateListOf<Long>() }
    RemoveDialogs(removing, fromPhone = true, onRemoved = onBack)
    fun decide(id: Long, goes: Boolean) {
        if (goes) going += id
        at++
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.sort_title), onBack) {
            if (at > 0) TextButton({ at--; pile?.getOrNull(at)?.let { going -= it.id } }) { Text(stringResource(R.string.undo)) }
        }
        val images = pile ?: return@Column Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        val current = images.getOrNull(at)
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = ScreenEdge), Alignment.Center) {
            if (current == null) {
                EmptyState(R.drawable.ic_check, stringResource(if (going.isEmpty()) R.string.storage_empty else R.string.sort_done))
            } else {
                key(current.id) { SortCard(current) { decide(current.id, it) } }
            }
        }
        val freed = report?.let { state -> state.frees(state.rows.filter { it.id in going }) } ?: 0
        if (current != null) {
            Text(
                "${at + 1} / ${images.size}  ·  ${size(current.fileSize)}", Modifier.fillMaxWidth().padding(vertical = 6.dp), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = ScreenEdge), Arrangement.spacedBy(12.dp)) {
                FilledTonalButton({ decide(current.id, true) }, Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Icon(painterResource(R.drawable.ic_delete), null, Modifier.size(20.dp))
                    Text(stringResource(R.string.delete), Modifier.padding(start = 8.dp))
                }
                Button({ decide(current.id, false) }, Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp))
                    Text(stringResource(R.string.sort_keep), Modifier.padding(start = 8.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(pluralStringResource(R.plurals.cleanup_selected, going.size, going.size, size(freed)), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Button({ removing.ask(going.toList()) }, enabled = going.isNotEmpty()) { Text(stringResource(R.string.sort_finish)) }
        }
    }
}

@Composable
private fun SortCard(image: Screenshot, onDecide: (Boolean) -> Unit) {
    var moved by remember { mutableStateOf(0f) }
    val far = with(LocalDensity.current) { 110.dp.toPx() }
    val decide by rememberUpdatedState(onDecide)
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            translationX = moved
            rotationZ = moved / 60f
        }.pointerInput(image.id) {
            detectHorizontalDragGestures(
                onDragEnd = { if (moved < -far) decide(true) else if (moved > far) decide(false) else moved = 0f },
                onDragCancel = { moved = 0f },
            ) { change, by ->
                change.consume()
                moved += by
            }
        }.clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerLow),
        Alignment.Center,
    ) {
        AsyncImage(image.uri, image.displayName, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        if (kotlin.math.abs(moved) > far / 3) {
            Icon(
                painterResource(if (moved < 0) R.drawable.ic_delete else R.drawable.ic_check), null,
                Modifier.size(72.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), CircleShape).padding(16.dp),
                if (moved < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun size(bytes: Long): String = Formatter.formatFileSize(LocalContext.current, bytes)

private fun day(row: StoredRow) = Instant.ofEpochMilli(row.date).atZone(ZoneId.systemDefault()).toLocalDate().shown()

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
