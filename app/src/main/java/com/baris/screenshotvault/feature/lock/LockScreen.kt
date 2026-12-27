package com.baris.screenshotvault.feature.lock

import com.baris.screenshotvault.core.security.BiometricGate
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.IconBadge
import com.baris.screenshotvault.core.security.AppLock
import com.baris.screenshotvault.core.security.DeviceAuthenticator
import com.baris.screenshotvault.core.security.LockAction
import com.baris.screenshotvault.core.security.LockError

class LockController(val appLock: AppLock, val authenticator: DeviceAuthenticator, val biometrics: BiometricGate)

val LocalLockController = staticCompositionLocalOf<LockController> { error("No LockController") }

/** Shown in place of the whole app, so nothing from the library is composed behind it. */
@Composable
fun LockScreen(controller: LockController) {
    val lock = controller.appLock
    val context = LocalContext.current
    LifecycleResumeEffect(lock.autoPrompt, lock.deviceSecure) {
        if (lock.consumeAutoPrompt()) controller.authenticator.authenticate(LockAction.Unlock)
        onPauseOrDispose {}
    }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IconBadge(R.drawable.ic_lock)
            Text(
                stringResource(R.string.lock_screen_title),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            if (!lock.deviceSecure) {
                LockMessage(stringResource(R.string.lock_removed), Modifier.widthIn(max = 360.dp))
                Button(onClick = { openSecuritySettings(context) }) {
                    Text(stringResource(R.string.lock_open_settings))
                }
            } else {
                lock.error?.let { LockMessage(stringResource(it.message), Modifier.widthIn(max = 360.dp)) }
                Button(
                    onClick = { controller.authenticator.authenticate(LockAction.Unlock) },
                    modifier = Modifier.widthIn(min = 200.dp).heightIn(min = 52.dp),
                ) {
                    Text(stringResource(R.string.lock_unlock))
                }
                if (lock.error != null) {
                    TextButton(onClick = { controller.authenticator.useScreenLock(LockAction.Unlock) }) {
                        Text(stringResource(R.string.lock_use_screen_lock))
                    }
                }
            }
        }
    }
}

@Composable
fun LockMessage(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

val LockError.message: Int
    get() = when (this) {
        LockError.TOO_MANY_ATTEMPTS -> R.string.lock_too_many
        LockError.FAILED -> R.string.lock_failed
    }

fun openSecuritySettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            // Nothing to open; the text on screen says what to do.
        }
    }
}
