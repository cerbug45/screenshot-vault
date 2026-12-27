package com.baris.screenshotvault.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.data.backup.BackupError
import com.baris.screenshotvault.data.backup.BackupManager
import com.baris.screenshotvault.data.backup.BackupState
import com.baris.screenshotvault.feature.lock.LocalLockController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class BackupViewModel @Inject constructor(val manager: BackupManager) : ViewModel()

@Composable
fun BackupSection(viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.manager.state.collectAsStateWithLifecycle()
    // A picker can return after the app has locked.
    val lock = LocalLockController.current.appLock
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
        if (it != null) lock.whenUnlocked { viewModel.manager.startExport(it) }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) lock.whenUnlocked { viewModel.manager.startImport(it) }
    }
    val idle = state != BackupState.Working
    Group {
        Status(stringResource(R.string.backup_text))
        GroupRow(
            stringResource(R.string.backup_export),
            Modifier.clickable(enabled = idle) { export.launch("screenshot-vault-backup.zip") },
            icon = R.drawable.ic_backup,
        )
        GroupRow(
            stringResource(R.string.backup_import),
            Modifier.clickable(enabled = idle) { import.launch(arrayOf("application/zip", "application/octet-stream")) },
            icon = R.drawable.ic_restore,
        )
        BackupStatus(state)
    }
}

@Composable
private fun BackupStatus(state: BackupState) {
    when (state) {
        BackupState.Idle -> Unit
        BackupState.Working -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
        is BackupState.Exported -> {
            Status(stringResource(R.string.backup_exported, state.saved, state.skipped))
            if (state.textOmitted > 0) Status(stringResource(R.string.backup_text_omitted, state.textOmitted))
        }
        is BackupState.Imported -> {
            Status(stringResource(R.string.backup_imported, state.restored, state.existing, state.skipped))
            if (state.albumsUnmatched > 0) {
                Status(stringResource(R.string.backup_album_unmatched, state.albumsUnmatched))
            }
        }
        is BackupState.Error -> {
            Status(
                stringResource(
                    when (state.error) {
                        BackupError.INVALID -> R.string.backup_invalid
                        BackupError.UNSUPPORTED -> R.string.backup_unsupported
                        BackupError.NO_SPACE -> R.string.backup_no_space
                        BackupError.UNKNOWN -> R.string.backup_error
                    },
                ),
                MaterialTheme.colorScheme.error,
            )
            // The invalid-file message already says that nothing changed.
            if (state.restoring && state.error != BackupError.INVALID) {
                Status(stringResource(R.string.backup_nothing_restored))
            }
        }
    }
}

@Composable
private fun Status(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}
