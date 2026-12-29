package com.baris.screenshotvault.feature.relation

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.Link
import com.baris.screenshotvault.core.database.OrganizerDao
import com.baris.screenshotvault.core.designsystem.Loading
import com.baris.screenshotvault.core.designsystem.ChoiceField
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.insight.RelationKind
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.TagSource
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.gallery.ScreenshotThumbnail
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@get:StringRes
val RelationKind.label: Int
    get() = when (this) {
        RelationKind.DOCUMENT -> R.string.relation_document
        RelationKind.PRODUCT -> R.string.relation_product
        RelationKind.TRIP -> R.string.relation_trip
        RelationKind.EVENT -> R.string.relation_event
        RelationKind.PERSON -> R.string.relation_person
        RelationKind.TOPIC -> R.string.relation_topic
    }

data class Related(val screenshot: Screenshot, val kind: RelationKind, val byUser: Boolean)

/** Null [image] until loaded. [connected] are those further away in the net, in order of their dates. */
data class Relations(val image: Screenshot?, val related: List<Related>, val connected: List<Screenshot>)

@HiltViewModel
class RelationsViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val organizer: OrganizerDao,
    repository: ScreenshotRepository,
) : ViewModel() {
    private val id: Long = checkNotNull(saved["id"])
    private val links = organizer.observeRelated(id)

    private val related = combine(links, repository.observeByIds(links.map { rows -> rows.map { it.id } })) { rows, images ->
        val byId = images.associateBy { it.id }
        rows.mapNotNull { row ->
            val kind = RelationKind.entries.firstOrNull { it.name == row.kind } ?: RelationKind.TOPIC
            byId[row.id]?.let { Related(it, kind, row.source == TagSource.USER) }
        }
    }

    val state: StateFlow<Relations?> = combine(
        repository.observeById(id), related, repository.observeByIds(organizer.observeLinks().map { connectedTo(id, it) }),
    ) { image, related, connected -> Relations(image, related, connected.sortedBy { if (it.dateModified > 0) it.dateModified else it.dateAdded }) }
        .catch { emit(Relations(null, emptyList(), emptyList())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun change(other: Long, kind: RelationKind) = decide(other, kind, isRemoved = false)

    fun remove(other: Long, kind: RelationKind) = decide(other, kind, isRemoved = true)

    private fun decide(other: Long, kind: RelationKind, isRemoved: Boolean) {
        viewModelScope.launch {
            try {
                organizer.decideRelation(minOf(id, other), maxOf(id, other), kind.name, isRemoved)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Nothing was written; the screen shows what there is.
            }
        }
    }
}

private const val STEPS = 3
private const val MOST_CONNECTED = 60

/** Images reached from [id] over at most a few others, without those joined with it directly. */
internal fun connectedTo(id: Long, links: List<Link>): List<Long> {
    val next = HashMap<Long, MutableList<Long>>()
    links.forEach {
        next.getOrPut(it.firstId) { mutableListOf() } += it.secondId
        next.getOrPut(it.secondId) { mutableListOf() } += it.firstId
    }
    val seen = linkedSetOf(id)
    var edge = listOf(id)
    repeat(STEPS) { edge = edge.flatMap { next[it].orEmpty() }.distinct().filter { seen.size < MOST_CONNECTED && seen.add(it) } }
    return seen.toList() - id - next[id].orEmpty().toSet()
}

/** On the detail screen: the images that belong to this one, or nothing if there are none. */
@Composable
fun RelatedSection(onOpen: (Long) -> Unit, onAll: () -> Unit, viewModel: RelationsViewModel = hiltViewModel()) {
    val related = viewModel.state.collectAsStateWithLifecycle().value?.related.orEmpty()
    if (related.isEmpty()) return
    SectionTitle(stringResource(R.string.related_title), Modifier.padding(top = 8.dp), stringResource(R.string.see_all), onAll)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(related.take(12), key = { it.screenshot.id }) { item ->
            Column(Modifier.size(width = 96.dp, height = 164.dp), Arrangement.spacedBy(4.dp)) {
                ScreenshotThumbnail(item.screenshot, onOpen, Modifier.fillMaxWidth().aspectRatio(3f / 4f))
                Text(stringResource(item.kind.label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
        }
    }
}

@Composable
fun RelationsRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, onCenter: (Long) -> Unit, viewModel: RelationsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.related_network), onBack)
        val current = state ?: return@Column Loading()
        val image = current.image
        if (image == null || current.related.isEmpty()) return@Column EmptyState(R.drawable.ic_link, stringResource(R.string.related_none))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp)) {
            Net(image, current.related, onOpen, onCenter)
            SectionTitle(stringResource(R.string.related_title))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                current.related.forEach { related ->
                    val other = related.screenshot.id
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        ScreenshotThumbnail(related.screenshot, onOpen, Modifier.size(56.dp, 74.dp))
                        Box(Modifier.weight(1f)) {
                            ChoiceField(
                                if (related.byUser) stringResource(R.string.related_by_you) else stringResource(R.string.category_automatic),
                                related.kind, RelationKind.entries, { stringResource(it.label) },
                            ) { viewModel.change(other, it) }
                        }
                        IconButton(onClick = { viewModel.remove(other, related.kind) }) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.related_remove))
                        }
                    }
                }
            }
            if (current.connected.isNotEmpty()) {
                SectionTitle(stringResource(R.string.related_all), Modifier.padding(top = 8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(current.connected, key = { it.id }) { ScreenshotThumbnail(it, onOpen, Modifier.size(84.dp, 112.dp)) }
                }
            }
        }
    }
}

private const val AROUND = 8

/** The image in the middle of those it belongs to. Touching one puts it in the middle. */
@Composable
private fun Net(image: Screenshot, related: List<Related>, onOpen: (Long) -> Unit, onCenter: (Long) -> Unit) {
    val around = related.take(AROUND)
    val line = MaterialTheme.colorScheme.primary
    BoxWithConstraints(Modifier.fillMaxWidth(), Alignment.Center) {
        val side = minOf(maxWidth, 360.dp)
        val node = side * 0.17f
        val middle = side * 0.24f
        val radius = side * 0.38f
        fun angle(index: Int) = 2 * PI * index / around.size - PI / 2
        Box(Modifier.widthIn(max = side).aspectRatio(1f), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                around.forEachIndexed { index, item ->
                    val end = Offset(center.x + (radius.toPx() * cos(angle(index))).toFloat(), center.y + (radius.toPx() * sin(angle(index))).toFloat())
                    // What the user joined is drawn stronger than what was only found.
                    drawLine(line.copy(alpha = if (item.byUser) 1f else 0.45f), center, end, (if (item.byUser) 3.dp else 1.5.dp).toPx())
                }
            }
            around.forEachIndexed { index, item ->
                ScreenshotThumbnail(
                    item.screenshot, onCenter,
                    Modifier.offset(radius * cos(angle(index)).toFloat(), radius * sin(angle(index)).toFloat()).size(node, node * 1.25f),
                )
            }
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primary) {
                ScreenshotThumbnail(image, onOpen, Modifier.padding(3.dp).size(middle, middle * 1.25f))
            }
        }
    }
}
