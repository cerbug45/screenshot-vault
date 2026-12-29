package com.baris.screenshotvault

import com.baris.screenshotvault.data.importing.FolderWatch
import com.baris.screenshotvault.data.analysis.wakeAnalysis
import com.baris.screenshotvault.data.analysis.AnalysisControl
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.baris.screenshotvault.core.security.ActivityBiometricGate
import com.baris.screenshotvault.core.security.SecureScreens
import com.baris.screenshotvault.data.vault.Vault
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.fragment.app.FragmentActivity
import com.baris.screenshotvault.core.designsystem.VaultTheme
import com.baris.screenshotvault.core.navigation.VaultNavHost
import com.baris.screenshotvault.core.security.AppLock
import com.baris.screenshotvault.core.security.DeviceAuthenticator
import com.baris.screenshotvault.core.settings.AppPrefs
import com.baris.screenshotvault.core.settings.ThemeMode
import com.baris.screenshotvault.feature.lock.LocalLockController
import com.baris.screenshotvault.feature.lock.LockController
import com.baris.screenshotvault.feature.lock.LockScreen
import com.baris.screenshotvault.feature.onboarding.OnboardingScreen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** A FragmentActivity because BiometricPrompt needs one. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    @Inject lateinit var folderWatch: FolderWatch

    @Inject lateinit var analysisControl: AnalysisControl

    @Inject lateinit var appLock: AppLock
    @Inject lateinit var vault: Vault
    private lateinit var authenticator: DeviceAuthenticator

    /** True when a notification was touched, until the screen it leads to is open. */
    private var wantsReminders by mutableStateOf(false)

    private val confirmCredential = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) appLock.authSucceeded() else appLock.authFailed(null)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            appLock.onLaunch()
            wantsReminders = intent.getBooleanExtra(EXTRA_REMINDERS, false)
        }
        secureWindow(appLock.enabled || SecureScreens.active)
        enableEdgeToEdge()
        authenticator = DeviceAuthenticator(this, appLock, confirmCredential)
        authenticator.refreshDeviceSecurity()
        val controller = LockController(appLock, authenticator, ActivityBiometricGate(this))
        val prefs = AppPrefs(this)
        setContent {
            val dark = when (prefs.theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // System bar icons must follow the chosen theme, not the device's.
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            // Keeps navigation and saveable screen state while the app is locked.
            val appState = rememberSaveableStateHolder()
            val locked = appLock.locked
            val enabled = appLock.enabled
            val secret = SecureScreens.active
            SideEffect {
                secureWindow(enabled || secret)
                // Undoes onStop's hiding: after a recomposition, what is composed matches the lock.
                contentView().visibility = View.VISIBLE
            }
            VaultTheme(darkTheme = dark) {
                CompositionLocalProvider(LocalLockController provides controller) {
                    if (locked) {
                        LockScreen(controller)
                    } else {
                        appState.SaveableStateProvider("app") {
                            if (prefs.onboardingDone) VaultNavHost(prefs, wantsReminders) { wantsReminders = false } else OnboardingScreen { prefs.onboardingDone = true }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_REMINDERS, false)) wantsReminders = true
    }

    override fun onStart() {
        // Before super, so the decision is made before any activity result is delivered.
        appLock.onStart()
        authenticator.refreshDeviceSecurity()
        super.onStart()
        if (!appLock.locked) contentView().visibility = View.VISIBLE
        lifecycleScope.launch { runCatching { wakeAnalysis(applicationContext, analysisControl) } }
        lifecycleScope.launch { runCatching { folderWatch.check() } }
    }

    override fun onResume() {
        super.onResume()
        authenticator.refreshDeviceSecurity()
        if (!appLock.locked) contentView().visibility = View.VISIBLE
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        appLock.onStop()
        // The vault never stays open behind another app.
        vault.close()
        // Composition pauses while stopped. Hiding stops an old frame from showing on return.
        if ((appLock.enabled && !appLock.locked) || SecureScreens.active) contentView().visibility = View.INVISIBLE
    }

    companion object {
        const val EXTRA_REMINDERS = "reminders"
    }

    private fun contentView(): View = findViewById(android.R.id.content)

    /** Blocks screenshots and hides the app's picture among recent apps. */
    private fun secureWindow(secure: Boolean) {
        // Another app must not lie on top either, neither to read along nor to catch or steer what is touched.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) window.setHideOverlayWindows(secure)
        // Before Android 12 a touch through such a window is ignored, but only where it matters: some people dim their screen that way.
        contentView().filterTouchesWhenObscured = SecureScreens.active
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
