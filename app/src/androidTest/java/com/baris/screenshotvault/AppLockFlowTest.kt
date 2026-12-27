package com.baris.screenshotvault

import androidx.compose.ui.test.hasTestTag
import com.baris.screenshotvault.feature.home.TAG_HOME
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.security.AppLockEntryPoint
import com.baris.screenshotvault.core.security.LockAction
import dagger.hilt.android.EntryPointAccessors
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Drives the real lock state; the system prompt itself needs a manual device test. */
@RunWith(AndroidJUnit4::class)
class AppLockFlowTest {
    @get:Rule(order = 0)
    val onboarded = OnboardingDoneRule()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val appLock =
        EntryPointAccessors.fromApplication(instrumentation.targetContext, AppLockEntryPoint::class.java).appLock()

    private fun set(enabled: Boolean) = instrumentation.runOnMainSync {
        appLock.request(LockAction.SetEnabled(enabled))
        appLock.authSucceeded()
    }

    @After
    fun turnOff() = set(false)

    @Test
    fun lockedAppComposesNoContent() {
        set(true)
        instrumentation.runOnMainSync { appLock.onLaunch() }
        compose.waitForIdle()
        compose.onNode(hasText(compose.activity.getString(R.string.lock_screen_title))).assertExists()
        compose.onNode(hasTestTag(TAG_HOME)).assertDoesNotExist()
        compose.onNode(hasText(compose.activity.getString(R.string.nav_vault))).assertDoesNotExist()
    }
}
