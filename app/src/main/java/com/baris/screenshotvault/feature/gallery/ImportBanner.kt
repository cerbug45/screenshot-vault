package com.baris.screenshotvault.feature.gallery

import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.baris.screenshotvault.R
import com.baris.screenshotvault.data.importing.ImportState
import com.baris.screenshotvault.domain.model.ImportError
import com.baris.screenshotvault.domain.model.ImportResult

private const val WAITING_AFTER_MS = 3_000L

/** How the import is going, wherever it was started. Takes no room when there is nothing to say. */
@Composable
fun ImportBanner(
    state: ImportState,
    onCancel: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state == ImportState.Idle) return
    var confirmCancel by remember { mutableStateOf(false) }
    var showErrors by remember { mutableStateOf(false) }
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 4.dp)) {
            when (state) {
                is ImportState.Running -> {
                    // A wait of a moment comes and goes between images; saying so each time would make the screen jump.
                    var stillWaiting by remember { mutableStateOf(false) }
                    LaunchedEffect(state.waiting) {
                        stillWaiting = false
                        if (state.waiting) {
                            delay(WAITING_AFTER_MS)
                            stillWaiting = true
                        }
                    }
                    Headline(stringResource(R.string.importing, state.done, state.total))
                    if (state.preparing) Detail(stringResource(R.string.import_preparing))
                    else if (stillWaiting && state.waiting) Detail(stringResource(R.string.import_waiting))
                    Progress(state.done, state.total)
                    Actions {
                        TextButton(onClick = { confirmCancel = true }) { Text(stringResource(R.string.import_cancel)) }
                    }
                }
                is ImportState.Paused -> {
                    Headline(stringResource(R.string.importing, state.done, state.total))
                    Detail(stringResource(R.string.import_paused_space), MaterialTheme.colorScheme.error)
                    Progress(state.done, state.total)
                    Actions {
                        TextButton(onClick = { confirmCancel = true }) { Text(stringResource(R.string.import_cancel)) }
                        TextButton(onClick = onResume) { Text(stringResource(R.string.import_resume)) }
                    }
                }
                is ImportState.Finished -> {
                    Headline(pluralStringResource(R.plurals.imported, state.imported, state.imported))
                    if (state.duplicates > 0) {
                        Detail(pluralStringResource(R.plurals.duplicates, state.duplicates, state.duplicates))
                    }
                    if (state.cancelled > 0) {
                        Detail(pluralStringResource(R.plurals.import_cancelled, state.cancelled, state.cancelled))
                    }
                    if (state.failed > 0) {
                        Detail(
                            pluralStringResource(R.plurals.failed, state.failed, state.failed),
                            MaterialTheme.colorScheme.error,
                        )
                    }
                    Actions {
                        if (state.failed > 0) {
                            TextButton(onClick = { showErrors = true }) { Text(stringResource(R.string.import_show_errors)) }
                            if (state.retryable > 0) {
                                TextButton(onClick = onRetry) { Text(stringResource(R.string.import_retry)) }
                            }
                        }
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.dismiss)) }
                    }
                }
                ImportState.Idle -> Unit
            }
        }
    }
    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            text = { Text(stringResource(R.string.import_cancel_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmCancel = false
                    onCancel()
                }) { Text(stringResource(R.string.import_cancel)) }
            },
            dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text(stringResource(R.string.back)) } },
        )
    }
    if (showErrors && state is ImportState.Finished) {
        AlertDialog(
            onDismissRequest = { showErrors = false },
            title = { Text(stringResource(R.string.import_errors_title)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(state.failures) { Failure(it) }
                }
            },
            confirmButton = { TextButton(onClick = { showErrors = false }) { Text(stringResource(R.string.dismiss)) } },
        )
    }
}

@Composable
private fun Headline(text: String) = Text(text, style = MaterialTheme.typography.titleSmall)

@Composable
private fun Detail(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color)

/** Side by side while they fit, and on more lines in longer languages or larger type. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(content: @Composable () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { content() }
}

@Composable
private fun Progress(done: Int, total: Int) {
    LinearProgressIndicator(
        progress = { done.toFloat() / total },
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
    )
}

@Composable
private fun Failure(failure: ImportResult.Failed) {
    val reason = stringResource(
        when (failure.error) {
            ImportError.INACCESSIBLE -> R.string.error_inaccessible
            ImportError.UNSUPPORTED_TYPE -> R.string.error_type
            ImportError.CORRUPT -> R.string.error_corrupt
            ImportError.NO_SPACE -> R.string.error_space
            ImportError.NEEDS_RESELECT -> R.string.error_needs_reselect
            ImportError.UNKNOWN -> R.string.error_unknown
        },
    )
    Text(listOfNotNull(failure.name, reason).joinToString(": "), Modifier.padding(vertical = 4.dp))
}
