package com.baris.screenshotvault.feature.smart

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.OrganizerDao
import com.baris.screenshotvault.core.database.SmartAlbumEntity
import com.baris.screenshotvault.core.database.TagCount
import com.baris.screenshotvault.core.designsystem.ChoiceChip
import com.baris.screenshotvault.core.designsystem.ChoiceField
import com.baris.screenshotvault.core.designsystem.ConfirmDialog
import com.baris.screenshotvault.core.designsystem.DayField
import com.baris.screenshotvault.core.designsystem.EditDialog
import com.baris.screenshotvault.core.designsystem.IconBadge
import com.baris.screenshotvault.core.designsystem.Loading
import com.baris.screenshotvault.core.designsystem.MoreMenu
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.designsystem.TextFieldRow
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.SearchFilters
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.category.label
import com.baris.screenshotvault.feature.cloud.CloudSheet
import com.baris.screenshotvault.feature.detail.label
import com.baris.screenshotvault.feature.gallery.GridState
import com.baris.screenshotvault.feature.gallery.GridStateContent
import com.baris.screenshotvault.feature.gallery.ScreenshotThumbnail
import com.baris.screenshotvault.feature.gallery.SelectionBar
import com.baris.screenshotvault.feature.gallery.SelectionHeader
import com.baris.screenshotvault.feature.gallery.asGridState
import com.baris.screenshotvault.feature.gallery.rememberSelection
import com.baris.screenshotvault.feature.search.SearchPeriod
import com.baris.screenshotvault.feature.search.label
import com.baris.screenshotvault.feature.tags.label
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** An album as the list shows it. */
data class AlbumCard(val album: SmartAlbumEntity, val count: Int, val cover: Screenshot?)

/** An album the library has the images for. [key] is how it is remembered when turned down. */
data class AlbumIdea(val key: String, val type: DocumentType?, val merchant: String?, val images: Int)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SmartAlbumsViewModel @Inject constructor(
    private val organizer: OrganizerDao,
    private val repository: ScreenshotRepository,
) : ViewModel() {
    /** Null until the database has answered. */
    val albums: StateFlow<List<AlbumCard>?> = organizer.observeAlbums()
        .flatMapLatest { albums -> if (albums.isEmpty()) flowOf(emptyList()) else combine(albums.map(::card)) { it.toList() } }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun card(album: SmartAlbumEntity): Flow<AlbumCard> {
        val rules = AlbumRules.read(album.rules)
        return repository.find(rules.text, rules.filters(LocalDate.now()), 1).map { AlbumCard(album, it.total, it.hits.firstOrNull()?.screenshot) }
    }

    val ideas: StateFlow<List<AlbumIdea>> = combine(
        organizer.observeDocumentTypes(FEW), organizer.observeMerchants(FEW), organizer.observeDismissals(), organizer.observeAlbums(),
    ) { types, merchants, dismissed, albums ->
        val rules = albums.map { AlbumRules.read(it.rules) }
        val ofTypes = types.mapNotNull { found ->
            DocumentType.entries.firstOrNull { it.name == found.name }?.let { AlbumIdea("album:${it.name}", it, null, found.images) }
        }
        val ofShops = merchants.map { AlbumIdea("album:shop:${it.name}", null, it.name, it.images) }
        (ofTypes + ofShops).filter { idea ->
            idea.key !in dismissed && rules.none { if (idea.type != null) it.document == idea.type else it.text.equals(idea.merchant, ignoreCase = true) }
        }
    }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tags: StateFlow<List<TagCount>> = organizer.observeTags()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun add(name: String, rules: AlbumRules) = run {
        organizer.addAlbum(SmartAlbumEntity(name = name.trim(), rules = rules.write(), createdAt = System.currentTimeMillis()))
    }

    fun dismiss(idea: AlbumIdea) = run { organizer.dismiss(idea.key) }

    private fun run(action: suspend () -> Unit) = viewModelScope.launch {
        try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Nothing was written; the list shows what there is.
        }
    }

    private companion object {
        const val FEW = 3
    }
}

@Composable
fun SmartAlbumsRoute(onBack: () -> Unit, onAlbum: (Long) -> Unit, viewModel: SmartAlbumsViewModel = hiltViewModel()) {
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val ideas by viewModel.ideas.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.smart_title), onBack)
        val all = albums ?: return@Column Loading()
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = ScreenEdge),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.smart_about), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (all.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                    IconBadge(R.drawable.ic_smart)
                    Text(stringResource(R.string.smart_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            all.forEach { card -> AlbumRow(card) { onAlbum(card.album.id) } }
            if (ideas.isNotEmpty()) SectionTitle(stringResource(R.string.smart_suggested))
            ideas.forEach { idea ->
                val name = idea.merchant ?: idea.type?.label?.let { stringResource(it) }.orEmpty()
                Idea(name, idea.images, { viewModel.dismiss(idea) }) {
                    viewModel.add(name, AlbumRules(text = idea.merchant.orEmpty(), document = idea.type))
                }
            }
        }
        Button({ adding = true }, Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.smart_new))
        }
    }
    if (adding) {
        AlbumEditor(R.string.smart_new, "", AlbumRules(), tags, { adding = false }) { name, rules -> adding = false; viewModel.add(name, rules) }
    }
}

@Composable
private fun AlbumRow(card: AlbumCard, onClick: () -> Unit) {
    Surface(onClick, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            val cover = Modifier.size(56.dp)
            if (card.cover != null) {
                ScreenshotThumbnail(card.cover, { onClick() }, cover)
            } else {
                Surface(cover, MaterialTheme.shapes.small, MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Icon(painterResource(R.drawable.ic_smart), null, Modifier.padding(16.dp), MaterialTheme.colorScheme.primary)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(card.album.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    pluralStringResource(R.plurals.images_count, card.count, card.count),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Idea(name: String, images: Int, onDismiss: () -> Unit, onAdd: () -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_bulb), null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(
                pluralStringResource(R.plurals.images_count, images, images),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onAdd) { Text(stringResource(R.string.smart_add)) }
        IconButton(onDismiss) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.smart_dismiss, name), Modifier.size(18.dp)) }
    }
}

/** Keeps half-made rules when the phone is turned. */
private val rulesSaver = Saver<AlbumRules, String>({ it.write() }, { AlbumRules.read(it) })

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlbumEditor(
    title: Int,
    initialName: String,
    initial: AlbumRules,
    tags: List<TagCount>,
    onDismiss: () -> Unit,
    onSave: (String, AlbumRules) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var text by rememberSaveable { mutableStateOf(initial.text) }
    var rules by rememberSaveable(stateSaver = rulesSaver) { mutableStateOf(initial) }
    var ownDates by rememberSaveable { mutableStateOf(initial.from != null || initial.to != null) }
    val complete = rules.copy(text = text)
    val any = stringResource(R.string.smart_any)
    EditDialog(stringResource(title), onDismiss, { onSave(name, complete) }, canSave = name.isNotBlank() && !complete.isEmpty) {
        TextFieldRow(stringResource(R.string.smart_name), name, { name = it }, maxLength = 50)
        TextFieldRow(stringResource(R.string.smart_text), text, { text = it })
        Text(stringResource(R.string.smart_text_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChoiceField(stringResource(R.string.category_title), rules.category, listOf(null) + CatalogCategory.sorted, { it?.let { stringResource(it.label) } ?: any }) {
            rules = rules.copy(category = it)
        }
        ChoiceField(
            stringResource(R.string.filter_kind), rules.format, listOf(null) + ContentFormat.entries.filter { it.label != null },
            { it?.label?.let { label -> stringResource(label) } ?: any },
        ) { rules = rules.copy(format = it) }
        ChoiceField(
            stringResource(R.string.doc_kind), rules.document, listOf(null) + DocumentType.entries.filter { it != DocumentType.NONE },
            { it?.label?.let { label -> stringResource(label) } ?: any },
        ) { rules = rules.copy(document = it) }
        val whenOptions = listOf(any) + SearchPeriod.entries.map { stringResource(it.label) } + stringResource(R.string.smart_dates_own)
        val chosen = if (ownDates) whenOptions.lastIndex else rules.period?.let { it.ordinal + 1 } ?: 0
        ChoiceField(stringResource(R.string.filter_when), chosen, whenOptions.indices.toList(), { whenOptions[it] }) {
            ownDates = it == whenOptions.lastIndex
            rules = rules.copy(period = SearchPeriod.entries.getOrNull(it - 1), from = null, to = null)
        }
        if (ownDates) {
            DayField(stringResource(R.string.smart_from), rules.from, { rules = rules.copy(from = it) }) { rules = rules.copy(from = null) }
            DayField(stringResource(R.string.smart_to), rules.to, { rules = rules.copy(to = it) }) { rules = rules.copy(to = null) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.filter_favorites), Modifier.weight(1f))
            Switch(rules.favoritesOnly, { rules = rules.copy(favoritesOnly = it) })
        }
        if (tags.isNotEmpty()) {
            Text(stringResource(R.string.tags_screen), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tags.sortedBy { it.key != null }.take(MOST_TAGS).forEach { tag ->
                    val value = tag.customName ?: SearchFilters.tagKey(tag.key.orEmpty())
                    val on = value in rules.tags
                    ChoiceChip(on, { rules = rules.copy(tags = if (on) rules.tags - value else rules.tags + value) }, tag.label())
                }
            }
        }
        if (complete.isEmpty) Text(stringResource(R.string.smart_rule_needed), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private const val MOST_TAGS = 24
private const val PAGE = 120

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SmartAlbumViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val organizer: OrganizerDao,
    private val repository: ScreenshotRepository,
) : ViewModel() {
    private val id: Long = checkNotNull(saved["id"])
    private val limit = MutableStateFlow(PAGE)
    private val mutableDeleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = mutableDeleted

    val album: StateFlow<SmartAlbumEntity?> = organizer.observeAlbum(id)
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val tags: StateFlow<List<TagCount>> = organizer.observeTags()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val grid: StateFlow<GridState> = combine(organizer.observeAlbum(id).map { it?.rules }.distinctUntilChanged(), limit) { rules, size -> rules to size }
        .flatMapLatest { (rules, size) ->
            val read = AlbumRules.read(rules.orEmpty())
            repository.find(read.text, read.filters(LocalDate.now()), size).map { found -> found.hits.map { it.screenshot } }
        }
        .asGridState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GridState.Loading)

    fun loadMore() { limit.value += PAGE }

    /** Every image of the album, also those the grid has not come to yet. */
    private val mutableAll = MutableStateFlow<List<Long>?>(null)
    val all: StateFlow<List<Long>?> = mutableAll

    fun findAll() = run {
        val rules = AlbumRules.read(album.value?.rules.orEmpty())
        mutableAll.value = repository.findIds(rules.text, rules.filters(LocalDate.now()))
    }

    fun allShown() { mutableAll.value = null }

    fun change(name: String, rules: AlbumRules) = run { organizer.changeAlbum(id, name.trim(), rules.write()) }

    fun delete() = run {
        organizer.deleteAlbum(id)
        mutableDeleted.value = true
    }

    private fun run(action: suspend () -> Unit) = viewModelScope.launch {
        try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Nothing was written; the screen shows what there is.
        }
    }
}

@Composable
fun SmartAlbumRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: SmartAlbumViewModel = hiltViewModel()) {
    val album by viewModel.album.collectAsStateWithLifecycle()
    val grid by viewModel.grid.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    val selection = rememberSelection()
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(deleted) { if (deleted) onBack() }
    val all by viewModel.all.collectAsStateWithLifecycle()
    all?.let { ids -> CloudSheet(ids.toSet(), album?.name, viewModel::allShown, viewModel::allShown) }
    Column(Modifier.fillMaxSize()) {
        if (selection.active) SelectionHeader(selection) else ScreenHeader(album?.name.orEmpty(), onBack) {
            if (album != null) {
                TextButton(selection::start) { Text(stringResource(R.string.select)) }
                MoreMenu(
                    stringResource(R.string.cloud_all) to { viewModel.findAll() },
                    stringResource(R.string.smart_edit) to { editing = true },
                    stringResource(R.string.smart_delete) to { deleting = true },
                )
            }
        }
        Column(Modifier.weight(1f)) {
            GridStateContent(
                grid, R.string.smart_empty, {}, onOpen, emptyIcon = R.drawable.ic_smart, selection = selection, onEndReached = viewModel::loadMore,
            )
        }
        SelectionBar(selection, cloudFolder = album?.name)
    }
    val current = album
    if (editing && current != null) {
        AlbumEditor(R.string.smart_edit, current.name, AlbumRules.read(current.rules), tags, { editing = false }) { name, rules ->
            editing = false
            viewModel.change(name, rules)
        }
    }
    if (deleting) {
        ConfirmDialog(
            stringResource(R.string.smart_delete), stringResource(R.string.smart_delete_text), stringResource(R.string.delete),
            { deleting = false }, viewModel::delete,
        )
    }
}

/** Turns what was just searched for into an album. */
@Composable
fun SaveAsAlbum(text: String, rules: AlbumRules, onDismiss: () -> Unit, viewModel: SmartAlbumsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    AlbumEditor(R.string.smart_save_search, text.trim().replaceFirstChar { it.uppercase() }, rules, tags, onDismiss) { name, complete ->
        onDismiss()
        viewModel.add(name, complete)
        Toast.makeText(context, R.string.smart_saved, Toast.LENGTH_SHORT).show()
    }
}
