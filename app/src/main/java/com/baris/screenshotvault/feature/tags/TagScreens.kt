package com.baris.screenshotvault.feature.tags

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import com.baris.screenshotvault.core.database.TagCount
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.ConfirmDialog
import com.baris.screenshotvault.core.designsystem.EditDialog
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.Loading
import com.baris.screenshotvault.core.designsystem.MoreMenu
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.designsystem.TextFieldRow
import com.baris.screenshotvault.domain.model.MAX_TAG_NAME
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.detail.tagLabelResource
import com.baris.screenshotvault.feature.gallery.GridState
import com.baris.screenshotvault.feature.gallery.GridStateContent
import com.baris.screenshotvault.feature.gallery.SelectionBar
import com.baris.screenshotvault.feature.gallery.SelectionHeader
import com.baris.screenshotvault.feature.gallery.asGridState
import com.baris.screenshotvault.feature.gallery.rememberSelection
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Composable
fun TagCount.label(): String = customName ?: key.orEmpty().let { key -> tagLabelResource(key)?.let { stringResource(it) } ?: stringResource(R.string.tag_unknown, key) }

@HiltViewModel
class TagsViewModel @Inject constructor(organizer: OrganizerDao) : ViewModel() {
    /** Null until the database has answered. */
    val tags: StateFlow<List<TagCount>?> = organizer.observeTags()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Every tag in the library, the user's own first. */
@Composable
fun TagsRoute(onBack: () -> Unit, onTag: (Long) -> Unit, viewModel: TagsViewModel = hiltViewModel()) {
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.tags_screen), onBack)
        val all = tags ?: return@Column Loading()
        if (all.isEmpty()) return@Column EmptyState(R.drawable.ic_tag, stringResource(R.string.tags_empty))
        val (own, found) = all.partition { it.key == null }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp)) {
            Tags(R.string.tags_own, own, onTag)
            Tags(R.string.tags_found, found, onTag)
        }
    }
}

@Composable
private fun Tags(title: Int, tags: List<TagCount>, onTag: (Long) -> Unit) {
    if (tags.isEmpty()) return
    SectionTitle(stringResource(title))
    Group {
        tags.forEach { tag ->
            GroupRow(tag.label(), Modifier.clickable { onTag(tag.id) }, icon = R.drawable.ic_tag) {
                Text(pluralStringResource(R.plurals.images_count, tag.images, tag.images), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Chevron()
            }
        }
    }
}

@HiltViewModel
class TagViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val organizer: OrganizerDao,
    repository: ScreenshotRepository,
) : ViewModel() {
    private val id: Long = checkNotNull(saved["id"])

    /** A row without a name stands for a tag that is gone, as after joining it with another one. */
    val tag: StateFlow<TagCount?> = organizer.observeTags()
        .map { tags -> tags.firstOrNull { it.id == id } ?: TagCount(id, null, null, 0) }
        .catch { emit(TagCount(id, null, null, 0)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val grid: StateFlow<GridState> = repository.observeByIds(organizer.observeTagged(id)).asGridState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GridState.Loading)

    fun rename(name: String) = run { organizer.renameTag(id, name.trim().replace(Regex("\\s+"), " ")) }

    fun delete() = run { organizer.deleteTag(id) }

    private fun run(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The tag stays as it was, and the screen shows it so.
            }
        }
    }
}

@Composable
fun TagRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: TagViewModel = hiltViewModel()) {
    val tag by viewModel.tag.collectAsStateWithLifecycle()
    val grid by viewModel.grid.collectAsStateWithLifecycle()
    val selection = rememberSelection()
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    val current = tag
    val isOwn = current?.customName != null
    val gone = current != null && current.key == null && !isOwn
    LaunchedEffect(gone) { if (gone) onBack() }

    Column(Modifier.fillMaxSize()) {
        val all = (grid as? GridState.Content)?.items?.map { it.id }.orEmpty()
        if (selection.active) SelectionHeader(selection, all) else ScreenHeader(if (gone) "" else current?.label().orEmpty(), onBack) {
            if (all.isNotEmpty()) TextButton(selection::start) { Text(stringResource(R.string.select)) }
            if (isOwn) {
                MoreMenu(
                    stringResource(R.string.tag_rename) to { name = current.customName.orEmpty(); renaming = true },
                    stringResource(R.string.tag_delete) to { deleting = true },
                )
            }
        }
        Column(Modifier.weight(1f)) {
            GridStateContent(grid, R.string.tag_no_images, {}, onOpen, emptyIcon = R.drawable.ic_tag, selection = selection)
        }
        SelectionBar(selection, cloudFolder = current?.label())
    }
    if (renaming) {
        EditDialog(
            stringResource(R.string.tag_rename), { renaming = false }, { renaming = false; viewModel.rename(name) }, name.isNotBlank(),
        ) { TextFieldRow(stringResource(R.string.tag_name), name, { name = it }, maxLength = MAX_TAG_NAME) }
    }
    if (deleting) {
        ConfirmDialog(
            stringResource(R.string.tag_delete), stringResource(R.string.tag_delete_text), stringResource(R.string.delete),
            { deleting = false }, viewModel::delete,
        )
    }
}
