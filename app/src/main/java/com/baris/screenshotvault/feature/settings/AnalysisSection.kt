package com.baris.screenshotvault.feature.settings

import com.baris.screenshotvault.data.ocr.OcrScheduler
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.category.VisualMapper
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.ConfirmDialog
import com.baris.screenshotvault.core.designsystem.EditDialog
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.data.analysis.AnalysisChoices
import com.baris.screenshotvault.data.analysis.AnalysisControl
import com.baris.screenshotvault.data.analysis.Pace
import com.baris.screenshotvault.data.ocr.OcrScript
import com.baris.screenshotvault.data.vision.VisualScheduler
import com.baris.screenshotvault.data.vision.VisualSwitch
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class AnalysisSettingsViewModel @Inject constructor(
    private val dao: ScreenshotDao,
    private val switch: VisualSwitch,
    private val scheduler: VisualScheduler,
    private val reader: OcrScheduler,
    val control: AnalysisControl,
) : ViewModel() {
    var enabled by mutableStateOf(switch.enabled)
        private set

    val pictures = dao.observeVisualCounts(VisualMapper.VERSION)
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val texts = dao.observeOcrCounts()
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun set(value: Boolean) {
        switch.enabled = value
        enabled = value
        if (value) scheduler.schedule() else scheduler.cancel()
    }

    fun retryFailed() = again {
        dao.retryAllFailed()
        dao.retryFailedVisual()
    }

    fun readAllAgain() = again { dao.readAllAgain() }

    private fun again(queue: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                queue()
                // Once the texts are done, this asks for the pictures as well.
                reader.schedule()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The counts stay as they are on screen, so the button can be used again.
            }
        }
    }
}

@get:StringRes
private val Pace.label: Int
    get() = when (this) {
        Pace.SAVING -> R.string.pace_saving
        Pace.BALANCED -> R.string.pace_balanced
        Pace.FAST -> R.string.pace_fast
    }

@get:StringRes
private val Pace.text: Int
    get() = when (this) {
        Pace.SAVING -> R.string.pace_saving_text
        Pace.BALANCED -> R.string.pace_balanced_text
        Pace.FAST -> R.string.pace_fast_text
    }

@get:StringRes
private val OcrScript.label: Int
    get() = when (this) {
        OcrScript.LATIN -> R.string.script_latin
        OcrScript.CHINESE -> R.string.script_chinese
        OcrScript.JAPANESE -> R.string.script_japanese
        OcrScript.KOREAN -> R.string.script_korean
        OcrScript.DEVANAGARI -> R.string.script_devanagari
    }

@Composable
fun AnalysisSection(viewModel: AnalysisSettingsViewModel = hiltViewModel()) {
    val pictures by viewModel.pictures.collectAsStateWithLifecycle()
    val texts by viewModel.texts.collectAsStateWithLifecycle()
    val choices by viewModel.control.choices.collectAsStateWithLifecycle()
    var choosing by rememberSaveable { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var rereading by rememberSaveable { mutableStateOf(false) }
    Group {
        GroupRow(
            stringResource(if (choices.paused) R.string.analysis_paused else R.string.statistics_text), icon = R.drawable.ic_text,
            text = texts?.let { counts(it.completed, it.total, it.failed) },
        ) {
            val unread = texts?.let { it.total - it.completed - it.failed } ?: 0
            if (choices.paused || unread > 0) {
                TextButton(if (choices.paused) viewModel.control::resume else viewModel.control::pause) {
                    Text(stringResource(if (choices.paused) R.string.analysis_resume else R.string.analysis_pause))
                }
            }
        }
        GroupRow(
            stringResource(R.string.visual_switch),
            Modifier.toggleable(value = viewModel.enabled, role = Role.Switch, onValueChange = viewModel::set),
            icon = R.drawable.ic_eye,
            text = pictures?.let { counts(it.done, it.total, it.failed) },
        ) { Switch(checked = viewModel.enabled, onCheckedChange = null) }
        if ((texts?.failed ?: 0) > 0 || ((pictures?.failed ?: 0) > 0 && viewModel.enabled)) {
            TextButton(onClick = viewModel::retryFailed, Modifier.padding(horizontal = 8.dp)) {
                Text(stringResource(R.string.retry))
            }
        }
        Background(choices.inBackground, viewModel.control::setInBackground)
        GroupRow(stringResource(R.string.advanced), Modifier.clickable { advanced = !advanced }, R.drawable.ic_settings) {
            Icon(painterResource(R.drawable.ic_expand), null, Modifier.rotate(if (advanced) 180f else 0f))
        }
    }
    if (advanced) Group(Modifier.padding(top = 12.dp)) {
        GroupRow(
            stringResource(R.string.scripts_title), Modifier.clickable { choosing = true }, R.drawable.ic_language,
            choices.scripts?.map { stringResource(it.label) }?.joinToString(", ") ?: stringResource(R.string.scripts_auto),
        ) { Chevron() }
        Paces(choices, viewModel.control::setPace)
        GroupRow(stringResource(R.string.read_again), Modifier.clickable { rereading = true }, R.drawable.ic_restore, stringResource(R.string.read_again_text))
    }
    if (rereading) {
        ConfirmDialog(stringResource(R.string.read_again), stringResource(R.string.read_again_note), stringResource(R.string.ocr_retry), { rereading = false }, viewModel::readAllAgain)
    }
    if (choosing) Scripts(choices.scripts, { choosing = false }) { choosing = false; viewModel.control.setScripts(it) }
}

@Composable
private fun counts(done: Int, total: Int, failed: Int): String =
    stringResource(R.string.analysis_counts, done, total, (total - done - failed).coerceAtLeast(0), failed)

/** Works without the permission too, but then Android does not show the notification that goes with it. */
@Composable
private fun Background(value: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onChange(true) }
    GroupRow(
        stringResource(R.string.analysis_background),
        Modifier.toggleable(value, role = Role.Switch) { on ->
            val mayAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            if (on && mayAsk) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else onChange(on)
        },
        R.drawable.ic_bell, stringResource(R.string.analysis_background_text),
    ) { Switch(value, onCheckedChange = null) }
}

@Composable
private fun Paces(choices: AnalysisChoices, onSelect: (Pace) -> Unit) {
    Text(
        stringResource(R.string.pace_title), Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Pace.entries.forEach { pace ->
        Choice(stringResource(pace.label), stringResource(pace.text), Modifier.selectable(choices.pace == pace, role = Role.RadioButton) { if (choices.pace != pace) onSelect(pace) }) {
            RadioButton(choices.pace == pace, onClick = null)
        }
    }
}

@Composable
private fun Scripts(current: Set<OcrScript>?, onDismiss: () -> Unit, onSave: (Set<OcrScript>?) -> Unit) {
    var automatic by remember { mutableStateOf(current == null) }
    var chosen by remember { mutableStateOf(current ?: setOf(OcrScript.LATIN)) }
    EditDialog(stringResource(R.string.scripts_title), onDismiss, { onSave(chosen.takeUnless { automatic }) }) {
        Choice(
            stringResource(R.string.scripts_auto), stringResource(R.string.scripts_auto_text),
            Modifier.toggleable(automatic, role = Role.Switch) { automatic = it },
        ) { Switch(automatic, onCheckedChange = null) }
        if (!automatic) Column {
            Text(stringResource(R.string.scripts_text))
            OcrScript.entries.forEach { script ->
                val fixed = script == OcrScript.LATIN
                Choice(
                    stringResource(script.label), null,
                    Modifier.toggleable(script in chosen, enabled = !fixed, role = Role.Checkbox) { chosen = if (it) chosen + script else chosen - script },
                ) { Checkbox(script in chosen, onCheckedChange = null, enabled = !fixed) }
            }
        }
    }
}

@Composable
private fun Choice(title: String, text: String?, modifier: Modifier, mark: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 4.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        mark()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
