package com.baris.screenshotvault

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.settings.AppPrefs
import org.junit.rules.ExternalResource

/** Runs before the activity starts, so screen tests open the app itself and not the introduction. */
class OnboardingDoneRule(private val done: Boolean = true) : ExternalResource() {
    override fun before() {
        InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences(AppPrefs.FILE, Context.MODE_PRIVATE)
            .edit().putBoolean(AppPrefs.ONBOARDING_DONE, done).commit()
        // Premium as from a code, so that screen tests can open every tool.
        InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("premium", Context.MODE_PRIVATE)
            .edit().putLong("until", System.currentTimeMillis() / 1000 + 86_400).commit()
    }
}
