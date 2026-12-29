package com.baris.screenshotvault.feature.vault

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.ChoiceChip
import com.baris.screenshotvault.core.designsystem.ConfirmDialog
import com.baris.screenshotvault.core.designsystem.IconBadge
import com.baris.screenshotvault.core.security.BiometricGate
import com.baris.screenshotvault.core.security.SecureScreen
import com.baris.screenshotvault.core.vault.SecretKind
import com.baris.screenshotvault.data.vault.UnlockResult
import com.baris.screenshotvault.data.vault.Vault
import com.baris.screenshotvault.data.vault.VaultState
import com.baris.screenshotvault.feature.lock.LocalLockController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [waitSeconds] counts down after too many wrong attempts. */
data class GateState(val busy: Boolean = false, val message: Message? = null, val waitSeconds: Long = 0) {
    enum class Message { WRONG, BIOMETRIC_GONE, FAILED }
}

@HiltViewModel
class VaultGateViewModel @Inject constructor(private val vault: Vault) : ViewModel() {
    val state = vault.state
    val secretKind: SecretKind get() = vault.secretKind ?: SecretKind.PIN
    val hasBiometrics: Boolean get() = vault.hasBiometrics

    private val mutableGate = MutableStateFlow(GateState())
    val gate = mutableGate.asStateFlow()

    init { viewModelScope.launch { countDown(vault.waitLeft()) } }

    fun create(secret: String, kind: SecretKind, fingerprint: BiometricGate? = null, title: String = "") = work {
        vault.create(secret.toCharArray(), kind)
        fingerprint?.let { enrol(it, title) }
    }

    /** Ties the open vault to the fingerprint. Cancelling leaves the PIN or password as the only way in. */
    private fun enrol(gate: BiometricGate, title: String) {
        val cipher = try {
            vault.cipherForSetup()
        } catch (_: Exception) {
            return
        }
        gate.release(cipher, title) { released ->
            if (released != null) viewModelScope.launch { runCatching { vault.enableBiometrics(released) } }
        }
    }

    fun unlock(secret: String, fingerprint: BiometricGate? = null, title: String = "") = work {
        val result = vault.unlock(secret.toCharArray())
        if (result !is UnlockResult.Refused) fingerprint?.let { enrol(it, title) }
        if (result is UnlockResult.Refused) {
            mutableGate.update { it.copy(message = GateState.Message.WRONG) }
            viewModelScope.launch { countDown(result.waitMs) }
        }
    }

    fun unlock(gate: BiometricGate, title: String) {
        val cipher = try {
            vault.cipherForUnlock()
        } catch (_: Exception) {
            null
        }
        if (cipher == null) {
            mutableGate.update { it.copy(message = GateState.Message.BIOMETRIC_GONE) }
            work { vault.disableBiometrics() }
            return
        }
        gate.release(cipher, title) { released ->
            if (released != null) work { if (!vault.unlock(released)) mutableGate.update { it.copy(message = GateState.Message.WRONG) } }
        }
    }

    fun destroy() = work { vault.destroy() }

    private suspend fun countDown(waitMs: Long) {
        var left = (waitMs + 999) / 1000
        while (left > 0) {
            mutableGate.update { it.copy(waitSeconds = left) }
            delay(1000)
            left--
        }
        mutableGate.update { it.copy(waitSeconds = 0) }
    }

    private fun work(action: suspend () -> Unit) {
        if (mutableGate.value.busy) return
        mutableGate.update { it.copy(busy = true, message = if (it.message == GateState.Message.BIOMETRIC_GONE) it.message else null) }
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutableGate.update { it.copy(message = GateState.Message.FAILED) }
            } finally {
                mutableGate.update { it.copy(busy = false) }
            }
        }
    }
}

/** Stands in front of the vault: sets it up the first time and opens it afterwards. */
@Composable
fun VaultGate(modifier: Modifier = Modifier, viewModel: VaultGateViewModel = hiltViewModel()) {
    SecureScreen()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val gate by viewModel.gate.collectAsStateWithLifecycle()
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally,
    ) {
        IconBadge(R.drawable.ic_vault)
        Column(Modifier.widthIn(max = 400.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            if (state == VaultState.NOT_SET) Setup(gate, viewModel) else Unlock(gate, viewModel)
        }
    }
}

@Composable
private fun Setup(gate: GateState, viewModel: VaultGateViewModel) {
    val biometrics = LocalLockController.current.biometrics
    val title = stringResource(R.string.vault_open_biometric)
    val canUseFinger = biometrics.isAvailable()
    var useFinger by rememberSaveable { mutableStateOf(true) }
    var kind by rememberSaveable { mutableStateOf(SecretKind.PIN) }
    // Not saveable: a secret does not belong into the state Android writes to disk.
    var secret by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    Text(stringResource(R.string.vault_about), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecretKind.entries.forEach { ChoiceChip(it == kind, { kind = it; secret = ""; again = "" }, stringResource(it.label)) }
    }
    SecretField(stringResource(kind.label), secret, kind, { secret = it }, ruleFor(kind, secret))
    SecretField(
        stringResource(R.string.vault_repeat), again, kind, { again = it },
        if (again.length >= secret.length && again != secret) stringResource(R.string.vault_different) else null,
    )
    Text(stringResource(R.string.vault_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (canUseFinger) FingerprintChoice(useFinger) { useFinger = it }
    GateMessage(gate)
    Submit(stringResource(R.string.vault_create), gate, kind.allows(secret) && secret == again) {
        viewModel.create(secret, kind, biometrics.takeIf { canUseFinger && useFinger }, title)
    }
}

@Composable
private fun Unlock(gate: GateState, viewModel: VaultGateViewModel) {
    val biometrics = LocalLockController.current.biometrics
    val title = stringResource(R.string.vault_open)
    val owner = LocalLockController.current.authenticator
    val kind = viewModel.secretKind
    var secret by remember { mutableStateOf("") }
    var forgot by rememberSaveable { mutableStateOf(false) }
    val ready = kind.accepts(secret) && gate.waitSeconds == 0L && !gate.busy
    val byFinger = viewModel.hasBiometrics && biometrics.isAvailable()
    // Offered to a vault that has no fingerprint yet: the next time, the finger is enough.
    val canAdd = !viewModel.hasBiometrics && biometrics.isAvailable()
    var add by rememberSaveable { mutableStateOf(true) }
    val addTitle = stringResource(R.string.vault_open_biometric)
    val open = {
        viewModel.unlock(secret, biometrics.takeIf { canAdd && add }, addTitle)
        secret = ""
    }
    // Asks once when the vault is reached, and only again when the person wants it.
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (byFinger && !asked) {
            asked = true
            viewModel.unlock(biometrics, title)
        }
    }
    SecretField(stringResource(kind.label), secret, kind, { secret = it }, null) { if (ready) open() }
    if (canAdd) FingerprintChoice(add) { add = it }
    GateMessage(gate)
    Submit(title, gate, ready, open)
    if (byFinger) {
        TextButton({ viewModel.unlock(biometrics, title) }) {
            Icon(painterResource(R.drawable.ic_fingerprint), null, Modifier.size(20.dp))
            Text(stringResource(R.string.vault_open_biometric), Modifier.padding(start = 8.dp))
        }
    }
    TextButton({ forgot = true }) { Text(stringResource(R.string.vault_forgot)) }
    if (forgot) {
        ConfirmDialog(
            stringResource(R.string.vault_destroy), stringResource(R.string.vault_warning) + "\n\n" + stringResource(R.string.vault_destroy_text),
            stringResource(R.string.delete), { forgot = false }, { owner.confirm(viewModel::destroy) },
        )
    }
}

@Composable
private fun FingerprintChoice(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Checkbox(checked, null)
        Text(stringResource(R.string.vault_open_biometric))
    }
}

@Composable
private fun Submit(label: String, gate: GateState, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled && !gate.busy) {
        if (gate.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(label)
    }
}

@Composable
private fun GateMessage(gate: GateState) {
    val text = when {
        gate.waitSeconds > 0 -> stringResource(R.string.vault_wait, "%d:%02d".format(gate.waitSeconds / 60, gate.waitSeconds % 60))
        gate.message == GateState.Message.WRONG -> stringResource(R.string.vault_wrong)
        gate.message == GateState.Message.BIOMETRIC_GONE -> stringResource(R.string.vault_biometric_gone)
        gate.message == GateState.Message.FAILED -> stringResource(R.string.error_unknown)
        else -> return
    }
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
}

/** Whether it can be chosen as a new one. */
fun SecretKind.allows(secret: String) = accepts(secret) && !isWeak(secret)

@Composable
fun ruleFor(kind: SecretKind, secret: String) = stringResource(if (kind.accepts(secret) && kind.isWeak(secret)) R.string.vault_weak else kind.rule)

val SecretKind.label: Int get() = if (this == SecretKind.PIN) R.string.vault_pin else R.string.vault_password
val SecretKind.rule: Int get() = if (this == SecretKind.PIN) R.string.vault_pin_rule else R.string.vault_password_rule

@Composable
fun SecretField(label: String, value: String, kind: SecretKind, onValue: (String) -> Unit, hint: String?, onDone: () -> Unit = {}) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, { if (it.length <= 128) onValue(it) }, Modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true, shape = MaterialTheme.shapes.medium, supportingText = hint?.let { { Text(it) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (kind == SecretKind.PIN) KeyboardType.NumberPassword else KeyboardType.Password, imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        trailingIcon = {
            IconButton({ visible = !visible }) {
                Icon(
                    painterResource(if (visible) R.drawable.ic_hide else R.drawable.ic_show),
                    stringResource(if (visible) R.string.secret_hide else R.string.secret_show),
                )
            }
        },
    )
}

/** The gate over another screen, for saving something from there. */
@Composable
fun VaultGateDialog(onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) { Surface(shape = MaterialTheme.shapes.extraLarge) { VaultGate() } }
}
