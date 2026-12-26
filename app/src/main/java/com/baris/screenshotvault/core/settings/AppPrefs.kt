package com.baris.screenshotvault.core.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** The few choices the app remembers. Read and written on the main thread. */
class AppPrefs(context: Context) {
    private val store = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private var themeState by mutableStateOf(
        ThemeMode.entries.firstOrNull { it.name == store.getString(THEME, null) } ?: ThemeMode.SYSTEM,
    )
    private var onboardingState by mutableStateOf(store.getBoolean(ONBOARDING_DONE, false))

    var theme: ThemeMode
        get() = themeState
        set(value) {
            themeState = value
            store.edit().putString(THEME, value.name).apply()
        }

    var onboardingDone: Boolean
        get() = onboardingState
        set(value) {
            onboardingState = value
            store.edit().putBoolean(ONBOARDING_DONE, value).apply()
        }

    companion object {
        const val FILE = "settings"
        const val THEME = "theme"
        const val ONBOARDING_DONE = "onboardingDone"
    }
}
