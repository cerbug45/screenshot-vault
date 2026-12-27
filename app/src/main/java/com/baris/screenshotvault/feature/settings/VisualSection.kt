package com.baris.screenshotvault.feature.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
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
class VisualSettingsViewModel @Inject constructor(
    private val dao: ScreenshotDao,
    private val switch: VisualSwitch,
    private val scheduler: VisualScheduler,
) : ViewModel() {
    var enabled by mutableStateOf(switch.enabled)
        private set

    val counts = dao.observeVisualCounts(VisualMapper.VERSION)
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun set(value: Boolean) {
        switch.enabled = value
        enabled = value
        if (value) scheduler.schedule() else scheduler.cancel()
    }

    fun retryFailed() {
        viewModelScope.launch {
            try {
                dao.retryFailedVisual()
                scheduler.schedule()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The count of failed images stays on screen, so the button can be used again.
            }
        }
    }
}

@Composable
fun VisualSection(viewModel: VisualSettingsViewModel = hiltViewModel()) {
    val counts by viewModel.counts.collectAsStateWithLifecycle()
    Group {
        GroupRow(
            stringResource(R.string.visual_switch),
            Modifier.toggleable(value = viewModel.enabled, role = Role.Switch, onValueChange = viewModel::set),
            icon = R.drawable.ic_eye,
            text = counts?.let { stringResource(R.string.visual_progress, it.done, it.total, it.failed) },
        ) { Switch(checked = viewModel.enabled, onCheckedChange = null) }
        val failed = counts?.failed ?: 0
        if (failed > 0 && viewModel.enabled) {
            TextButton(onClick = viewModel::retryFailed, Modifier.padding(horizontal = 8.dp)) {
                Text(stringResource(R.string.retry))
            }
        }
    }
}
