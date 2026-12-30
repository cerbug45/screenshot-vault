package com.baris.screenshotvault.feature.remove

import android.app.Activity
import android.content.IntentSender
import android.os.Build
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.data.removal.ImageRemover
import com.baris.screenshotvault.data.removal.RemovalPlan
import com.baris.screenshotvault.data.removal.RemovalResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface RemoveState {
    /** What is about to go and what that frees. The user has not decided yet. */
    data class Asking(val plan: RemovalPlan) : RemoveState

    /** Android has to ask about [sender] first. */
    data class Android(val sender: IntentSender, val number: Int) : RemoveState
    data class Working(val done: Int, val of: Int) : RemoveState
    data class Done(val result: RemovalResult) : RemoveState
}

/** Removes images: works out what that means, asks, lets Android ask, and then does it. */
@HiltViewModel
class RemoveViewModel @Inject constructor(private val remover: ImageRemover) : ViewModel() {
    private val mutableState = MutableStateFlow<RemoveState?>(null)
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    /** The files Android is asked about, a part at a time, and those it may delete. */
    private var plan: RemovalPlan? = null
    private var parts = ArrayDeque<List<Long>>()
    private val allowed = mutableSetOf<Long>()
    private var number = 0

    fun ask(ids: Collection<Long>) {
        if (ids.isEmpty() || job?.isActive == true) return
        job = viewModelScope.launch {
            mutableState.value = try {
                RemoveState.Asking(remover.plan(ids))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                RemoveState.Done(RemovalResult(failed = ids.size))
            }
        }
    }

    fun dismiss() { mutableState.value = null }

    fun confirm(withOriginals: Boolean) {
        val current = (mutableState.value as? RemoveState.Asking)?.plan ?: return
        plan = current
        allowed.clear()
        parts = ArrayDeque(if (withOriginals) current.toAsk.keys.chunked(PART) else emptyList())
        if (parts.isEmpty()) work(current, current.rows.map { it.id }.toSet(), withOriginals) else askAndroid()
    }

    private fun askAndroid() {
        val current = plan ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val sender = try {
            remover.request(parts.first().map(current.toAsk::getValue))
        } catch (_: Exception) {
            return answered(false)
        }
        mutableState.value = RemoveState.Android(sender, ++number)
    }

    /** What the user has told Android about the current part. */
    fun answered(isAllowed: Boolean) {
        val current = plan ?: return dismiss()
        val part = parts.removeFirstOrNull() ?: return dismiss()
        if (isAllowed) allowed += part
        if (isAllowed && parts.isNotEmpty()) return askAndroid()
        parts.clear()
        // After a no, only what the user has agreed to before is removed. Files the app can delete itself are part of the same wish.
        if (allowed.isEmpty()) return dismiss()
        work(current, if (isAllowed) current.rows.map { it.id }.toSet() else allowed.toSet(), withOriginals = true)
    }

    private fun work(plan: RemovalPlan, ids: Set<Long>, withOriginals: Boolean) {
        val rows = plan.rows.filter { it.id in ids }
        job = viewModelScope.launch {
            var result = RemovalResult()
            rows.forEachIndexed { index, row ->
                mutableState.value = RemoveState.Working(index, rows.size)
                result += remover.remove(row, plan, withOriginals)
            }
            mutableState.value = RemoveState.Done(result)
        }
    }

    private companion object {
        /** Android takes at most 2,000 files in one question. */
        const val PART = 1_000
    }
}

/**
 * The questions and the progress of removing images. Goes with a [RemoveViewModel] in the same screen, which is told what to
 * remove. [fromPhone] is what is chosen to begin with where files on the device could go too.
 */
@Composable
fun RemoveDialogs(viewModel: RemoveViewModel, fromPhone: Boolean = false, onRemoved: () -> Unit = {}) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val android = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { viewModel.answered(it.resultCode == Activity.RESULT_OK) }
    when (val current = state) {
        null -> Unit
        is RemoveState.Asking -> RemoveDialog(current.plan, fromPhone, viewModel::dismiss, viewModel::confirm)
        is RemoveState.Android -> {
            // Not again after the screen was turned while Android's question is open.
            var asked by rememberSaveable { mutableStateOf(0) }
            LaunchedEffect(current.number) {
                if (asked != current.number) {
                    asked = current.number
                    android.launch(IntentSenderRequest.Builder(current.sender).build())
                }
            }
        }
        is RemoveState.Working -> if (current.of > FEW) {
            AlertDialog(
                onDismissRequest = {},
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.removing, current.done, current.of))
                        LinearProgressIndicator({ current.done / current.of.toFloat() }, Modifier.fillMaxWidth())
                    }
                },
                confirmButton = {},
            )
        }
        is RemoveState.Done -> LaunchedEffect(current) {
            val result = current.result
            val lines = listOfNotNull(
                if (result.removed > 0) resources.getQuantityString(R.plurals.cleanup_done, result.removed, result.removed) else null,
                if (result.freed > 0) resources.getString(R.string.removed_freed, Formatter.formatFileSize(context, result.freed)) else null,
                if (result.failed > 0) resources.getQuantityString(R.plurals.cleanup_failed, result.failed, result.failed) else null,
            )
            if (lines.isNotEmpty()) Toast.makeText(context, lines.joinToString("\n"), Toast.LENGTH_LONG).show()
            viewModel.dismiss()
            if (result.removed > 0) onRemoved()
        }
    }
}

/** More than this takes long enough to show how far it is. */
private const val FEW = 20

/** Says exactly what goes and what that frees. */
@Composable
private fun RemoveDialog(plan: RemovalPlan, fromPhone: Boolean, onDismiss: () -> Unit, onConfirm: (Boolean) -> Unit) {
    val count = plan.rows.size
    val canDeleteFiles = plan.originals > 0
    var withOriginals by rememberSaveable { mutableStateOf(fromPhone && canDeleteFiles) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.selection_delete_title, count, count)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canDeleteFiles) {
                    Choice(!withOriginals, stringResource(R.string.remove_app), frees(plan, false)) { withOriginals = false }
                    Choice(withOriginals, stringResource(R.string.remove_phone), frees(plan, true)) { withOriginals = true }
                    if (withOriginals && plan.originals < count) {
                        val rest = count - plan.originals
                        if (plan.rows.any { it.id !in plan.direct && it.id !in plan.toAsk && it.storageType != com.baris.screenshotvault.core.database.STORAGE_COPY }) {
                            Text(pluralStringResource(R.plurals.remove_rest, rest, rest), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (withOriginals) Text(stringResource(R.string.cleanup_originals_warning), color = MaterialTheme.colorScheme.error)
                } else {
                    Text(stringResource(R.string.delete_message))
                    Text(frees(plan, false))
                }
            }
        },
        confirmButton = { TextButton({ onConfirm(withOriginals) }) { Text(stringResource(if (withOriginals) R.string.delete else R.string.delete_confirm)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun frees(plan: RemovalPlan, withOriginals: Boolean): String {
    val bytes = plan.frees(withOriginals)
    return if (bytes > 0) stringResource(R.string.cleanup_frees, Formatter.formatFileSize(LocalContext.current, bytes)) else stringResource(R.string.cleanup_frees_nothing)
}

@Composable
private fun Choice(selected: Boolean, title: String, text: String, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        RadioButton(selected, null)
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
