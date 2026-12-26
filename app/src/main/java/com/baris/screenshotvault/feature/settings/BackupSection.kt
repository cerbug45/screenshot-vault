package com.baris.screenshotvault.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.data.backup.BackupError
import com.baris.screenshotvault.data.backup.BackupManager
import com.baris.screenshotvault.data.backup.BackupState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.baris.screenshotvault.feature.lock.LocalLockController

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
    Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.backup_text))
    TextButton(onClick = { export.launch("screenshot-vault-backup.zip") }, enabled = idle) {
        Text(stringResource(R.string.backup_export))
    }
    TextButton(onClick = { import.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = idle) {
        Text(stringResource(R.string.backup_import))
    }
    when (val current = state) {
        BackupState.Idle -> Unit
        BackupState.Working -> LinearProgressIndicator()
        is BackupState.Exported -> {
            Text(stringResource(R.string.backup_exported, current.saved, current.skipped))
            if (current.textOmitted > 0) Text(stringResource(R.string.backup_text_omitted, current.textOmitted))
        }
        is BackupState.Imported -> {
            Text(stringResource(R.string.backup_imported, current.restored, current.existing, current.skipped))
            if (current.albumsUnmatched > 0) {
                Text(stringResource(R.string.backup_album_unmatched, current.albumsUnmatched))
            }
        }
        is BackupState.Error -> {
            Text(
                stringResource(
                    when (current.error) {
                        BackupError.INVALID -> R.string.backup_invalid
                        BackupError.UNSUPPORTED -> R.string.backup_unsupported
                        BackupError.NO_SPACE -> R.string.backup_no_space
                        BackupError.UNKNOWN -> R.string.backup_error
                    },
                ),
                color = MaterialTheme.colorScheme.error,
            )
            // The invalid-file message already says that nothing changed.
            if (current.restoring && current.error != BackupError.INVALID) {
                Text(stringResource(R.string.backup_nothing_restored))
            }
        }
    }
}
