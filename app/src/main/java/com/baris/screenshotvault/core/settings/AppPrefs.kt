package com.baris.screenshotvault.core.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.baris.screenshotvault.core.security.LockSettings
import com.baris.screenshotvault.core.security.LockTimeout

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** The few choices the app remembers. Read and written on the main thread. */
class AppPrefs(context: Context) : LockSettings {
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

    /** Whether the user has answered the offer to show the progress of reading as a notification. */
    var askedForProgress: Boolean
        get() = store.getBoolean("askedForProgress", false)
        set(value) {
            store.edit().putBoolean("askedForProgress", value).apply()
        }

    // Written at once: a lock that was just turned on must survive the process being killed.
    override var lockEnabled: Boolean
        get() = store.getBoolean(LOCK_ENABLED, false)
        set(value) {
            store.edit().putBoolean(LOCK_ENABLED, value).commit()
        }

    override var lockTimeout: LockTimeout
        get() = LockTimeout.entries.firstOrNull { it.name == store.getString(LOCK_TIMEOUT, null) }
            ?: LockTimeout.SECONDS_30
        set(value) {
            store.edit().putString(LOCK_TIMEOUT, value.name).commit()
        }

    companion object {
        const val FILE = "settings"
        const val THEME = "theme"
        const val ONBOARDING_DONE = "onboardingDone"
        const val LOCK_ENABLED = "lockEnabled"
        const val LOCK_TIMEOUT = "lockTimeout"
    }
}
