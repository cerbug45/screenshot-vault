package com.baris.screenshotvault.feature.gallery

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.OrganizerDao
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.remember
import com.baris.screenshotvault.core.designsystem.ConfirmDialog
import com.baris.screenshotvault.core.premium.PremiumFeature
import com.baris.screenshotvault.feature.premium.PremiumMark
import com.baris.screenshotvault.feature.premium.premiumGate
import com.baris.screenshotvault.feature.share.ShareStatus
import com.baris.screenshotvault.feature.share.ShareViewModel
import com.baris.screenshotvault.core.designsystem.EditDialog
import com.baris.screenshotvault.core.designsystem.TextFieldRow
import com.baris.screenshotvault.core.insight.RelationKind
import com.baris.screenshotvault.domain.model.MAX_TAG_NAME
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.category.CategoryPicker
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The images marked for doing something with all of them. */
@Stable
class Selection(initial: Set<Long> = emptySet()) {
    var ids by mutableStateOf(initial)
        private set
    val active: Boolean get() = ids.isNotEmpty()

    fun toggle(id: Long) { ids = if (id in ids) ids - id else ids + id }

    fun clear() { ids = emptySet() }

    fun selectAll(all: Collection<Long>) { ids = all.toSet() }
}

/** Going back first ends the selection. */
@Composable
fun rememberSelection(): Selection {
    val selection = rememberSaveable(saver = Saver({ it.ids.toLongArray() }, { Selection(it.toSet()) })) { Selection() }
    BackHandler(selection.active) { selection.clear() }
    return selection
}

@HiltViewModel
class SelectionViewModel @Inject constructor(
    private val repository: ScreenshotRepository,
    private val organizer: OrganizerDao,
) : ViewModel() {
    enum class Result { DONE, LINKED, FAILED }

    private val mutableResult = MutableStateFlow<Result?>(null)
    val result = mutableResult.asStateFlow()

    fun shown() { mutableResult.value = null }

    fun favorite(ids: Set<Long>) = run { ids.forEach { repository.setFavorite(it, true) } }

    fun tag(ids: Set<Long>, name: String) = run { ids.forEach { repository.addTag(it, name) } }

    fun file(ids: Set<Long>, category: com.baris.screenshotvault.domain.model.CatalogCategory) = run { ids.forEach { repository.setCategory(it, category) } }

    /** Joins every one with the first, so that they form one net without a line between each two. */
    fun relate(ids: Set<Long>) = run(Result.LINKED) {
        val sorted = ids.sorted()
        sorted.drop(1).forEach { organizer.decideRelation(sorted.first(), it, RelationKind.TOPIC.name, isRemoved = false) }
    }

    fun delete(ids: Set<Long>) = run { ids.forEach { repository.delete(it) } }

    private fun run(result: Result = Result.DONE, action: suspend () -> Unit) {
        viewModelScope.launch {
            mutableResult.value = try {
                action()
                result
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Result.FAILED
            }
        }
    }
}

/** Takes the place of a screen's header while images are marked. */
@Composable
fun SelectionHeader(selection: Selection) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = selection::clear) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.selection_end)) }
        Text(
            pluralStringResource(R.plurals.selection_count, selection.ids.size, selection.ids.size),
            style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )
    }
}

private enum class Ask { TAG, CATEGORY, DELETE }

/** What can be done with the marked images. */
@Composable
fun SelectionBar(
    selection: Selection, modifier: Modifier = Modifier, viewModel: SelectionViewModel = hiltViewModel(), sharing: ShareViewModel = hiltViewModel(),
) {
    ShareStatus(sharing)
    val pdf = premiumGate(PremiumFeature.PDF)
    var more by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val result by viewModel.result.collectAsStateWithLifecycle()
    var ask by rememberSaveable { mutableStateOf<Ask?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(result) {
        when (result) {
            null -> return@LaunchedEffect
            SelectionViewModel.Result.FAILED -> Toast.makeText(context, R.string.error_unknown, Toast.LENGTH_LONG).show()
            SelectionViewModel.Result.LINKED -> Toast.makeText(context, R.string.related_done, Toast.LENGTH_SHORT).show()
            SelectionViewModel.Result.DONE -> Unit
        }
        viewModel.shown()
    }
    if (!selection.active) return
    fun finish(action: (Set<Long>) -> Unit) {
        action(selection.ids)
        selection.clear()
        ask = null
    }
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
            val one = Modifier.weight(1f)
            Action(R.drawable.ic_share, stringResource(R.string.share), one) { sharing.images(selection.ids) }
            Action(R.drawable.ic_tag, stringResource(R.string.tag_add), one) { name = ""; ask = Ask.TAG }
            Action(R.drawable.ic_category, stringResource(R.string.category_title), one) { ask = Ask.CATEGORY }
            Action(R.drawable.ic_delete, stringResource(R.string.delete), one) { ask = Ask.DELETE }
            Box(one) {
                Action(R.drawable.ic_more, stringResource(R.string.more), Modifier.fillMaxWidth()) { more = true }
                DropdownMenu(more, { more = false }) {
                    DropdownMenuItem({ Text(stringResource(R.string.favorite)) }, { more = false; finish(viewModel::favorite) })
                    if (selection.ids.size > 1) DropdownMenuItem({ Text(stringResource(R.string.selection_relate)) }, { more = false; finish(viewModel::relate) })
                    DropdownMenuItem(
                        { Text(stringResource(R.string.share_pdf)) }, { more = false; pdf { sharing.pdf(selection.ids.sorted()) } },
                        trailingIcon = { PremiumMark(PremiumFeature.PDF) },
                    )
                }
            }
        }
    }
    when (ask) {
        Ask.TAG -> EditDialog(stringResource(R.string.tag_add), { ask = null }, { finish { viewModel.tag(it, name) } }, name.isNotBlank()) {
            TextFieldRow(stringResource(R.string.tag_name), name, { name = it }, maxLength = MAX_TAG_NAME)
        }
        Ask.CATEGORY -> CategoryPicker(null, onDismiss = { ask = null }) { category -> finish { viewModel.file(it, category) } }
        Ask.DELETE -> ConfirmDialog(
            pluralStringResource(R.plurals.selection_delete_title, selection.ids.size, selection.ids.size),
            stringResource(R.string.delete_message), stringResource(R.string.delete_confirm), { ask = null },
        ) { finish(viewModel::delete) }
        null -> Unit
    }
}

@Composable
private fun Action(@DrawableRes icon: Int, label: String, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick, modifier, enabled, shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(painterResource(icon), contentDescription = null)
            Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
        }
    }
}
