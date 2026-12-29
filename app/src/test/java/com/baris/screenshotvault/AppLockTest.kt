package com.baris.screenshotvault

import com.baris.screenshotvault.core.security.AppLock
import com.baris.screenshotvault.core.security.LockAction
import com.baris.screenshotvault.core.security.LockError
import com.baris.screenshotvault.core.security.LockSettings
import com.baris.screenshotvault.core.security.LockTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    private class Settings(
        override var lockEnabled: Boolean = false,
        override var lockTimeout: LockTimeout = LockTimeout.SECONDS_30,
    ) : LockSettings

    private var time = 1_000L
    private fun lock(settings: Settings = Settings(lockEnabled = true)) = AppLock(settings) { time }

    private fun AppLock.unlock() {
        request(LockAction.Unlock)
        authSucceeded()
    }

    private fun AppLock.leaveFor(millis: Long) {
        onStop()
        time += millis
        onStart()
    }

    @Test
    fun offByDefaultAndNeverLocks() {
        val lock = lock(Settings())
        lock.onLaunch()
        lock.leaveFor(1_000_000)
        lock.onDeviceSecurity(false)
        assertFalse(lock.locked)
    }

    @Test
    fun newProcessAndNewLaunchStartLocked() {
        val lock = lock()
        assertTrue(lock.locked)
        lock.unlock()
        lock.onLaunch()
        assertTrue(lock.locked)
    }

    @Test
    fun timeoutBoundary() {
        val lock = lock()
        lock.unlock()
        lock.leaveFor(29_999)
        assertFalse(lock.locked)
        lock.leaveFor(30_000)
        assertTrue(lock.locked)
    }

    @Test
    fun immediatelyLocksOnReturn() {
        val lock = lock(Settings(true, LockTimeout.IMMEDIATELY))
        lock.unlock()
        lock.leaveFor(0)
        assertTrue(lock.locked)
    }

    @Test
    fun promptOpensOnceAndCancelDoesNotReopenIt() {
        val lock = lock()
        assertTrue(lock.consumeAutoPrompt())
        lock.request(LockAction.Unlock)
        // The device's PIN screen stops and restarts the activity.
        lock.leaveFor(5_000)
        lock.authFailed(null)
        assertFalse(lock.consumeAutoPrompt())
        assertTrue(lock.locked)
    }

    @Test
    fun leavingAfterACancelDoesNotReopenThePrompt() {
        val lock = lock()
        lock.consumeAutoPrompt()
        lock.request(LockAction.Unlock)
        lock.authFailed(null)
        lock.leaveFor(60_000)
        assertFalse(lock.consumeAutoPrompt())
    }

    @Test
    fun pickerResultWaitsForUnlock() {
        val lock = lock()
        var runs = 0
        lock.whenUnlocked { runs++ }
        assertEquals(0, runs)
        lock.unlock()
        assertEquals(1, runs)
    }

    @Test
    fun pickerResultIsDroppedAfterCancel() {
        val lock = lock()
        var runs = 0
        lock.whenUnlocked { runs++ }
        lock.request(LockAction.Unlock)
        lock.authFailed(null)
        lock.unlock()
        assertEquals(0, runs)
    }

    @Test
    fun lockoutStaysLocked() {
        val lock = lock()
        lock.request(LockAction.Unlock)
        lock.authFailed(LockError.TOO_MANY_ATTEMPTS)
        assertTrue(lock.locked)
        assertEquals(LockError.TOO_MANY_ATTEMPTS, lock.error)
    }

    @Test
    fun successWithoutARequestIsIgnored() {
        val lock = lock()
        lock.authSucceeded()
        assertTrue(lock.locked)
    }

    @Test
    fun removedScreenLockKeepsTheAppClosed() {
        val settings = Settings(lockEnabled = true)
        val lock = lock(settings)
        lock.unlock()
        lock.onDeviceSecurity(false)
        assertTrue(lock.locked)
        assertFalse(lock.consumeAutoPrompt())
        assertTrue(settings.lockEnabled)
    }

    @Test
    fun settingsChangeOnlyAfterSuccess() {
        val settings = Settings()
        val lock = lock(settings)
        lock.request(LockAction.SetEnabled(true))
        lock.authFailed(null)
        assertFalse(settings.lockEnabled)
        lock.request(LockAction.SetEnabled(true))
        lock.authSucceeded()
        assertTrue(settings.lockEnabled)
        assertFalse(lock.locked)
    }

    @Test
    fun confirmingASettingOnThePinScreenDoesNotLeaveTheAppLocked() {
        val settings = Settings(true, LockTimeout.IMMEDIATELY)
        val lock = lock(settings)
        lock.unlock()
        lock.request(LockAction.SetEnabled(false))
        lock.leaveFor(3_000)
        lock.authSucceeded()
        assertFalse(lock.locked)
        assertFalse(settings.lockEnabled)
    }

    @Test
    fun anActionOfTheOwnerRunsOnceAndOnlyAfterSuccess() {
        val lock = lock(Settings())
        var runs = 0
        lock.request(LockAction.Run { runs++ })
        lock.authFailed(null)
        lock.authSucceeded()
        assertEquals(0, runs)
        lock.request(LockAction.Run { runs++ })
        lock.authSucceeded()
        lock.authSucceeded()
        assertEquals(1, runs)
    }
}
