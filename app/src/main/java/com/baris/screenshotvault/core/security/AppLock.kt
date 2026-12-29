package com.baris.screenshotvault.core.security

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.baris.screenshotvault.core.settings.AppPrefs
import dagger.Module
import dagger.Provides
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** How long the app may stay in the background before it asks again. */
enum class LockTimeout(val millis: Long) {
    IMMEDIATELY(0),
    SECONDS_30(30_000),
    MINUTE_1(60_000),
    MINUTES_5(300_000),
}

interface LockSettings {
    var lockEnabled: Boolean
    var lockTimeout: LockTimeout
}

/** What a successful authentication is for. */
sealed interface LockAction {
    data object Unlock : LockAction
    data class SetEnabled(val enabled: Boolean) : LockAction
    data class SetTimeout(val timeout: LockTimeout) : LockAction

    /** Something that only the owner of the device may do. */
    class Run(val action: () -> Unit) : LockAction
}

enum class LockError { TOO_MANY_ATTEMPTS, FAILED }

/**
 * The lock's state, held in memory only, so a new process always starts locked. Used on the main thread.
 *
 * [now] must keep counting while the device sleeps and ignore changes to the wall clock.
 */
class AppLock(private val settings: LockSettings, private val now: () -> Long) {
    var enabled by mutableStateOf(settings.lockEnabled)
        private set
    var timeout by mutableStateOf(settings.lockTimeout)
        private set
    var locked by mutableStateOf(settings.lockEnabled)
        private set

    /** True when the system prompt should open by itself, once. */
    var autoPrompt by mutableStateOf(settings.lockEnabled)
        private set
    var error by mutableStateOf<LockError?>(null)
        private set
    var deviceSecure by mutableStateOf(true)
        private set

    private var pending: LockAction? = null
    private var leftAt: Long? = null
    private var promptOnReturn = true
    private val held = mutableListOf<() -> Unit>()

    /**
     * Runs [action] now, or after the next successful authentication if the app is locked. For picker results,
     * which arrive before the person has been verified. Cancelling or leaving the app drops them.
     */
    fun whenUnlocked(action: () -> Unit) {
        if (locked) held += action else action()
    }

    /** The activity was created without saved state: the app was opened anew. */
    fun onLaunch() {
        if (!enabled) return
        pending = null
        leftAt = null
        held.clear()
        locked = true
        autoPrompt = true
    }

    /** Not to be called for configuration changes such as rotation. */
    fun onStop() {
        if (!enabled) return
        leftAt = now()
        // The device's own PIN screen also stops the activity. Coming back from it must not reopen the prompt,
        // or cancelling it would loop.
        promptOnReturn = pending == null
        if (locked && pending == null) held.clear()
    }

    fun onStart() {
        val left = leftAt ?: return
        leftAt = null
        // Only a fresh lock opens the prompt. After a cancel or a lockout the person has to ask.
        if (locked || now() - left < timeout.millis) return
        locked = true
        if (promptOnReturn) autoPrompt = true
    }

    /** Without a screen lock nobody can be verified, so an enabled lock stays closed. */
    fun onDeviceSecurity(secure: Boolean) {
        deviceSecure = secure
        if (!secure && enabled) {
            pending = null
            locked = true
            autoPrompt = false
        }
    }

    fun consumeAutoPrompt(): Boolean {
        val show = autoPrompt && locked && deviceSecure
        if (show) autoPrompt = false
        return show
    }

    fun request(action: LockAction) {
        pending = action
        error = null
    }

    /** Ignored unless something was requested in this process. */
    fun authSucceeded() {
        val action = pending ?: return
        pending = null
        error = null
        autoPrompt = false
        locked = false
        when (action) {
            LockAction.Unlock -> Unit
            is LockAction.SetEnabled -> {
                settings.lockEnabled = action.enabled
                enabled = action.enabled
            }
            is LockAction.SetTimeout -> {
                settings.lockTimeout = action.timeout
                timeout = action.timeout
            }
            is LockAction.Run -> action.action()
        }
        val ready = held.toList()
        held.clear()
        ready.forEach { it() }
    }

    /** [reason] is null when the person simply cancelled. */
    fun authFailed(reason: LockError?) {
        pending = null
        error = reason
        if (reason == null) held.clear()
    }
}

@Module
@InstallIn(SingletonComponent::class)
object AppLockModule {
    @Provides
    @Singleton
    fun provideAppLock(@ApplicationContext context: Context): AppLock =
        AppLock(AppPrefs(context), SystemClock::elapsedRealtime)
}

/** Lets instrumented tests drive the app's real lock. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppLockEntryPoint {
    fun appLock(): AppLock
}
