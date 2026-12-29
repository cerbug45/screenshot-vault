package com.baris.screenshotvault.feature.settings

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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.EditDialog
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.security.SecureScreen
import com.baris.screenshotvault.core.vault.SecretKind
import com.baris.screenshotvault.data.backup.BackupError
import com.baris.screenshotvault.data.backup.BackupManager
import com.baris.screenshotvault.data.backup.BackupState
import com.baris.screenshotvault.data.backup.BackupStep
import com.baris.screenshotvault.data.backup.ExportOptions
import com.baris.screenshotvault.data.backup.VaultChoice
import com.baris.screenshotvault.data.vault.Vault
import com.baris.screenshotvault.feature.lock.LocalLockController
import com.baris.screenshotvault.feature.vault.SecretField
import com.baris.screenshotvault.feature.vault.label
import com.baris.screenshotvault.feature.vault.allows
import com.baris.screenshotvault.feature.vault.ruleFor
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class BackupViewModel @Inject constructor(val manager: BackupManager, private val vault: Vault) : ViewModel() {
    /** Where the questions before a backup stand. READY: a place for the file can be chosen. */
    enum class Step { NONE, ASKING, BUSY, REFUSED, FAILED, READY }

    private val mutableStep = MutableStateFlow(Step.NONE)
    val step = mutableStep.asStateFlow()

    /** Null if there is no vault. */
    val vaultKind: SecretKind? get() = vault.secretKind

    /** What the user has decided on, while the file is being chosen. Never written anywhere. */
    private var options: ExportOptions? = null
    val isEncrypted: Boolean get() = options?.password != null

    fun ask() { mutableStep.value = Step.ASKING }

    fun cancel() { mutableStep.value = Step.NONE }

    fun prepare(password: String?, vaultSecret: String?) {
        if (mutableStep.value == Step.BUSY) return
        mutableStep.value = Step.BUSY
        viewModelScope.launch {
            mutableStep.value = try {
                val copy = vaultSecret?.let { vault.copyOut(it.toCharArray()) }
                if (vaultSecret != null && copy == null) {
                    Step.REFUSED
                } else {
                    options = ExportOptions(password?.toCharArray(), copy)
                    Step.READY
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Step.FAILED
            }
        }
    }

    fun export(target: android.net.Uri) {
        val chosen = options
        options = null
        if (chosen == null) manager.discard(target) else manager.startExport(target, chosen)
    }
}

@Composable
fun BackupSection(viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.manager.state.collectAsStateWithLifecycle()
    val step by viewModel.step.collectAsStateWithLifecycle()
    // A picker can return after the app has locked.
    val lock = LocalLockController.current.appLock
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        if (it != null) lock.whenUnlocked { viewModel.export(it) }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) lock.whenUnlocked { viewModel.manager.startImport(it) }
    }
    LaunchedEffect(step) {
        if (step == BackupViewModel.Step.READY) {
            viewModel.cancel()
            export.launch("screenshot-vault-${LocalDate.now()}." + if (viewModel.isEncrypted) "svbackup" else "zip")
        }
    }
    val idle = state !is BackupState.Working
    Group {
        Status(stringResource(R.string.backup_text))
        GroupRow(
            stringResource(R.string.backup_export),
            Modifier.clickable(enabled = idle, onClick = viewModel::ask),
            icon = R.drawable.ic_backup,
        )
        GroupRow(
            stringResource(R.string.backup_import),
            // Not every file provider knows what kind of file an encrypted backup is.
            Modifier.clickable(enabled = idle) { import.launch(arrayOf("*/*")) },
            icon = R.drawable.ic_restore,
        )
        BackupStatus(state)
    }
    if (step != BackupViewModel.Step.NONE && step != BackupViewModel.Step.READY) {
        ExportDialog(step, viewModel.vaultKind, viewModel::cancel, viewModel::prepare)
    }
    when (val question = state) {
        is BackupState.NeedsPassword -> PasswordDialog(question.wrong, viewModel.manager::dismiss) { viewModel.manager.answer(it.toCharArray()) }
        is BackupState.OtherVault -> OtherVaultDialog(question, viewModel.manager::dismiss, viewModel.manager::answer)
        else -> Unit
    }
}

@Composable
private fun ExportDialog(step: BackupViewModel.Step, vaultKind: SecretKind?, onDismiss: () -> Unit, onDone: (String?, String?) -> Unit) {
    SecureScreen()
    var encrypt by rememberSaveable { mutableStateOf(true) }
    var withVault by rememberSaveable { mutableStateOf(false) }
    // Not saveable: a password does not belong into the state Android writes to disk.
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    val takesVault = encrypt && withVault && vaultKind != null
    val ready = !encrypt || SecretKind.PASSWORD.allows(password) && password == again && (!takesVault || vaultKind.accepts(secret))
    EditDialog(
        stringResource(R.string.backup_export), onDismiss, { onDone(password.takeIf { encrypt }, secret.takeIf { takesVault }) },
        ready && step != BackupViewModel.Step.BUSY, stringResource(R.string.backup_choose_file),
    ) {
        SwitchRow(R.string.backup_encrypt, encrypt) { encrypt = it }
        if (!encrypt) {
            Text(stringResource(R.string.backup_open_note), color = MaterialTheme.colorScheme.error)
        } else {
            SecretField(stringResource(R.string.backup_password), password, SecretKind.PASSWORD, { password = it }, ruleFor(SecretKind.PASSWORD, password))
            SecretField(
                stringResource(R.string.vault_repeat), again, SecretKind.PASSWORD, { again = it },
                if (again.length >= password.length && again != password) stringResource(R.string.vault_different) else null,
            )
            Text(stringResource(R.string.backup_password_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (vaultKind != null) {
                SwitchRow(R.string.backup_include_vault, withVault) { withVault = it }
                if (withVault) SecretField(stringResource(vaultKind.label), secret, vaultKind, { secret = it }, null)
            }
        }
        when (step) {
            BackupViewModel.Step.REFUSED -> Problem(R.string.vault_wrong)
            BackupViewModel.Step.FAILED -> Problem(R.string.error_unknown)
            BackupViewModel.Step.BUSY -> LinearProgressIndicator(Modifier.fillMaxWidth())
            else -> Unit
        }
    }
}

@Composable
private fun PasswordDialog(wrong: Boolean, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    SecureScreen()
    var password by remember { mutableStateOf("") }
    EditDialog(stringResource(R.string.backup_import), onDismiss, { onDone(password) }, password.isNotEmpty(), stringResource(R.string.backup_continue)) {
        Text(stringResource(R.string.backup_password_needed))
        SecretField(stringResource(R.string.backup_password), password, SecretKind.PASSWORD, { password = it }, null) { if (password.isNotEmpty()) onDone(password) }
        if (wrong) Problem(R.string.backup_password_wrong)
    }
}

@Composable
private fun OtherVaultDialog(question: BackupState.OtherVault, onDismiss: () -> Unit, onDone: (VaultChoice) -> Unit) {
    SecureScreen()
    var theirs by remember { mutableStateOf("") }
    var own by remember { mutableStateOf("") }
    EditDialog(
        stringResource(R.string.backup_other_vault), onDismiss, { onDone(VaultChoice.Join(theirs.toCharArray(), own.toCharArray())) },
        question.kind.accepts(theirs) && question.ownKind.accepts(own), stringResource(R.string.backup_vault_join),
    ) {
        Text(stringResource(R.string.backup_other_vault_text))
        SecretField(stringResource(R.string.backup_vault_theirs), theirs, question.kind, { theirs = it }, stringResource(question.kind.label))
        SecretField(stringResource(R.string.backup_vault_own), own, question.ownKind, { own = it }, stringResource(question.ownKind.label))
        if (question.wrong) Problem(R.string.backup_vault_refused)
        TextButton({ onDone(VaultChoice.Skip) }) { Text(stringResource(R.string.backup_vault_skip)) }
    }
}

@Composable
private fun SwitchRow(@StringRes label: Int, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value, role = Role.Switch, onValueChange = onChange),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(value, onCheckedChange = null)
    }
}

@Composable
private fun Problem(@StringRes text: Int) =
    Text(stringResource(text), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, MaterialTheme.colorScheme.error)

@get:StringRes
private val BackupStep.label: Int
    get() = when (this) {
        BackupStep.SAVING -> R.string.backup_step_saving
        BackupStep.CHECKING -> R.string.backup_step_checking
        BackupStep.WRITING -> R.string.backup_step_writing
        BackupStep.READING -> R.string.backup_step_reading
        BackupStep.RESTORING -> R.string.backup_step_restoring
    }

@Composable
private fun BackupStatus(state: BackupState) {
    when (state) {
        BackupState.Idle, is BackupState.NeedsPassword, is BackupState.OtherVault -> Unit
        is BackupState.Working -> Column(Modifier.padding(bottom = 16.dp)) {
            Status(stringResource(state.step.label) + if (state.total > 0) " · ${state.done} / ${state.total}" else "")
            val bar = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            if (state.total > 0) LinearProgressIndicator({ state.done.toFloat() / state.total }, bar) else LinearProgressIndicator(bar)
        }
        is BackupState.Exported -> {
            Status(stringResource(R.string.backup_exported, state.saved, state.skipped))
            if (state.vault > 0) Status(stringResource(R.string.backup_vault_count, state.vault))
            if (state.textOmitted > 0) Status(stringResource(R.string.backup_text_omitted, state.textOmitted))
            Status(stringResource(if (state.encrypted) R.string.backup_checked_encrypted else R.string.backup_checked_open))
        }
        is BackupState.Imported -> {
            Status(stringResource(R.string.backup_imported, state.restored, state.existing, state.skipped))
            if (state.others > 0) Status(stringResource(R.string.backup_imported_others, state.others))
            if (state.vault > 0) Status(stringResource(R.string.backup_vault_count, state.vault))
            if (state.albumsUnmatched > 0) {
                Status(stringResource(R.string.backup_album_unmatched, state.albumsUnmatched))
            }
        }
        is BackupState.Interrupted -> Status(
            stringResource(if (state.restoring) R.string.backup_restore_interrupted else R.string.backup_interrupted), MaterialTheme.colorScheme.error,
        )
        is BackupState.Error -> {
            Status(
                stringResource(
                    when (state.error) {
                        BackupError.INVALID -> R.string.backup_invalid
                        BackupError.UNSUPPORTED -> R.string.backup_unsupported
                        BackupError.NO_SPACE -> R.string.backup_no_space
                        BackupError.PASSWORD -> R.string.backup_password_wrong
                        BackupError.VAULT -> R.string.backup_vault_refused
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
