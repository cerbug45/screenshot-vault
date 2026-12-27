package com.baris.screenshotvault.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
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
    Group {
        GroupRow(
            stringResource(R.string.lock_setting),
            Modifier.toggleable(value = lock.enabled, enabled = lock.deviceSecure, role = Role.Switch) {
                controller.authenticator.authenticate(LockAction.SetEnabled(it))
            },
            icon = R.drawable.ic_lock,
            text = stringResource(R.string.lock_setting_text),
        ) { Switch(checked = lock.enabled, onCheckedChange = null, enabled = lock.deviceSecure) }
        if (!lock.deviceSecure) {
            LockMessage(stringResource(R.string.lock_no_device_lock), Modifier.padding(horizontal = 16.dp))
            TextButton(onClick = { openSecuritySettings(context) }, Modifier.padding(horizontal = 8.dp)) {
                Text(stringResource(R.string.lock_open_settings))
            }
        }
        lock.error?.let { LockMessage(stringResource(it.message), Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
        if (lock.enabled) Timeouts(lock.timeout) { controller.authenticator.authenticate(LockAction.SetTimeout(it)) }
    }
}

@Composable
private fun Timeouts(selected: LockTimeout, onSelect: (LockTimeout) -> Unit) {
    Text(
        stringResource(R.string.lock_timeout_title),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
    )
    LockTimeout.entries.forEach { option ->
        Row(
            Modifier.fillMaxWidth()
                .selectable(selected = selected == option, role = Role.RadioButton) { if (selected != option) onSelect(option) }
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            RadioButton(selected = selected == option, onClick = null)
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
