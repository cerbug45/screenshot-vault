package com.baris.screenshotvault

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import com.baris.screenshotvault.core.designsystem.VaultTheme
import com.baris.screenshotvault.core.navigation.VaultNavHost
import com.baris.screenshotvault.core.settings.AppPrefs
import com.baris.screenshotvault.core.settings.ThemeMode
import com.baris.screenshotvault.feature.onboarding.OnboardingScreen
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
            VaultTheme(darkTheme = dark) {
                if (prefs.onboardingDone) VaultNavHost(prefs) else OnboardingScreen { prefs.onboardingDone = true }
            }
        }
    }
}
