package com.baris.screenshotvault.feature.vault

import androidx.compose.foundation.layout.size
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.EditDialog
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.SensitiveFound
import com.baris.screenshotvault.core.insight.SensitiveScanner
import com.baris.screenshotvault.core.vault.VaultEntry
import com.baris.screenshotvault.data.vault.Vault
import com.baris.screenshotvault.data.vault.VaultState
import com.baris.screenshotvault.data.vault.VaultTransfer
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.Subcategory
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class VaultSaveViewModel @Inject constructor(private val vault: Vault, private val transfer: VaultTransfer) : ViewModel() {
    enum class Notice(@StringRes val text: Int) { SAVED(R.string.vault_saved), MOVED(R.string.vault_moved), ORIGINAL_KEPT(R.string.vault_original_kept), FAILED(R.string.error_unknown) }

    val state = vault.state
    private val mutableNotice = MutableStateFlow<Notice?>(null)
    val notice = mutableNotice.asStateFlow()

    fun noticeShown() { mutableNotice.value = null }

    suspend fun canDeleteOriginal(item: Screenshot) = transfer.canDeleteOriginal(item)

    /** Only the text goes into the vault; the image stays where it is. */
    fun save(entry: VaultEntry, item: Screenshot) = run {
        vault.add(transfer.withSource(entry, item))
        Notice.SAVED
    }

    fun move(item: Screenshot, deleteOriginal: Boolean) = run { if (transfer.moveIn(item, deleteOriginal)) Notice.MOVED else Notice.ORIGINAL_KEPT }

    private fun run(action: suspend () -> Notice) {
        viewModelScope.launch {
            mutableNotice.value = try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Notice.FAILED
            }
        }
    }
}

/** Says how it went. It stands outside [SensitiveSection], which is gone with the image once that has been moved. */
@Composable
fun VaultNotices(onMoved: () -> Unit, viewModel: VaultSaveViewModel = hiltViewModel()) {
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(notice) {
        val current = notice ?: return@LaunchedEffect
        Toast.makeText(context, current.text, Toast.LENGTH_LONG).show()
        viewModel.noticeShown()
        if (current == VaultSaveViewModel.Notice.MOVED || current == VaultSaveViewModel.Notice.ORIGINAL_KEPT) onMoved()
    }
}

/** What the user wants to put into the vault, held while they open it. */
private sealed interface Wish {
    data class Text(val entry: VaultEntry) : Wish
    data object Image : Wish
}

/**
 * On the detail screen: sensitive information in the text, shown masked. Saving a text and moving the image are two
 * separate things, and neither happens without being asked for here. [moving] is set from the screen's menu.
 */
@Composable
fun SensitiveSection(item: Screenshot, type: DocumentType, moving: Boolean, onMoveHandled: () -> Unit, viewModel: VaultSaveViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var wish by remember { mutableStateOf<Wish?>(null) }
    LaunchedEffect(moving) {
        if (moving) wish = Wish.Image
        onMoveHandled()
    }
    val found = remember(item.text, type) { SensitiveScanner.scan(item.text, type, item.subcategory == Subcategory.SOCIAL_CHAT) }
    if (found.isNotEmpty()) {
        SectionTitle(stringResource(R.string.sensitive_title), Modifier.padding(top = 8.dp))
        Group { found.forEach { Found(it) { entry -> wish = Wish.Text(entry) } } }
    }
    when (val wanted = wish) {
        null -> Unit
        else -> if (state != VaultState.OPEN) VaultGateDialog { wish = null } else when (wanted) {
            is Wish.Text -> EntryEditor(wanted.entry, { wish = null }) { wish = null; viewModel.save(it, item) }
            Wish.Image -> MoveDialog(item, viewModel, { wish = null }) { wish = null; viewModel.move(item, it) }
        }
    }
}

@Composable
private fun Found(found: SensitiveFound, onSave: (VaultEntry) -> Unit) {
    val name = stringResource(found.kind.label)
    GroupRow(name, icon = R.drawable.ic_shield, text = found.value.ifEmpty { null }?.let(SensitiveScanner::masked)) {
        // A document or chat as a whole has no single value; it is moved as an image instead.
        if (found.value.isNotEmpty()) {
            Button({ onSave(VaultEntry(kind = found.kind, title = name, value = found.value, createdAt = System.currentTimeMillis())) }) {
                Icon(painterResource(R.drawable.ic_vault), null, Modifier.size(18.dp))
                Text(stringResource(R.string.vault_save), Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun MoveDialog(item: Screenshot, viewModel: VaultSaveViewModel, onDismiss: () -> Unit, onMove: (Boolean) -> Unit) {
    var possible by remember { mutableStateOf(false) }
    var original by remember { mutableStateOf(false) }
    LaunchedEffect(item.uri) { possible = viewModel.canDeleteOriginal(item) }
    EditDialog(stringResource(R.string.vault_move), onDismiss, { onMove(original) }, confirm = stringResource(R.string.vault_move_confirm)) {
        Text(stringResource(R.string.vault_move_text))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (possible) {
                Row(
                    Modifier.fillMaxWidth().toggleable(original, role = Role.Checkbox) { original = it }.padding(vertical = 8.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Checkbox(original, null)
                    Text(pluralStringResource(R.plurals.cleanup_originals, 1, 1))
                }
            }
            Text(
                stringResource(if (original) R.string.cleanup_originals_warning else R.string.vault_move_original_stays),
                color = if (original) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
