package com.baris.screenshotvault.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.security.LockAction
import com.baris.screenshotvault.core.security.LockTimeout
import com.baris.screenshotvault.feature.lock.LocalLockController
import com.baris.screenshotvault.feature.lock.LockMessage
import com.baris.screenshotvault.feature.lock.message
import com.baris.screenshotvault.feature.lock.openSecuritySettings

/** Every change here needs the person to be verified first. */
@Composable
fun AppLockSection() {
    val controller = LocalLockController.current
    val lock = controller.appLock
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        controller.authenticator.refreshDeviceSecurity()
        onPauseOrDispose {}
    }
    Text(stringResource(R.string.lock_title), style = MaterialTheme.typography.titleMedium)
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value = lock.enabled, enabled = lock.deviceSecure, role = Role.Switch) {
                controller.authenticator.authenticate(LockAction.SetEnabled(it))
            }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.lock_setting), Modifier.weight(1f))
        Switch(checked = lock.enabled, onCheckedChange = null, enabled = lock.deviceSecure)
    }
    Text(stringResource(R.string.lock_setting_text))
    if (!lock.deviceSecure) {
        LockMessage(stringResource(R.string.lock_no_device_lock))
        TextButton(onClick = { openSecuritySettings(context) }) { Text(stringResource(R.string.lock_open_settings)) }
    }
    lock.error?.let { LockMessage(stringResource(it.message)) }
    if (!lock.enabled) return
    Text(stringResource(R.string.lock_timeout_title), style = MaterialTheme.typography.titleSmall)
    LockTimeout.entries.forEach { option ->
        Row(
            Modifier.fillMaxWidth()
                .selectable(selected = lock.timeout == option, role = Role.RadioButton) {
                    if (lock.timeout != option) controller.authenticator.authenticate(LockAction.SetTimeout(option))
                }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RadioButton(selected = lock.timeout == option, onClick = null)
            Text(
                stringResource(
                    when (option) {
                        LockTimeout.IMMEDIATELY -> R.string.lock_timeout_immediately
                        LockTimeout.SECONDS_30 -> R.string.lock_timeout_30s
                        LockTimeout.MINUTE_1 -> R.string.lock_timeout_1m
                        LockTimeout.MINUTES_5 -> R.string.lock_timeout_5m
                    },
                ),
            )
        }
    }
}
