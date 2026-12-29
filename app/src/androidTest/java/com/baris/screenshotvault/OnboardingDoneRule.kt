package com.baris.screenshotvault

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.settings.AppPrefs
import com.baris.screenshotvault.feature.premium.Premium
import org.junit.rules.ExternalResource

/** Runs before the activity starts, so screen tests open the app itself and not the introduction. */
class OnboardingDoneRule(private val done: Boolean = true) : ExternalResource() {
    override fun before() {
        InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences(AppPrefs.FILE, Context.MODE_PRIVATE)
            .edit().putBoolean(AppPrefs.ONBOARDING_DONE, done).commit()
        // Premium as from a subscription, so that screen tests can open every tool.
        setPremium(true)
    }
}

/** Also counts for screens that are already open. */
fun setPremium(active: Boolean) {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    context.getSharedPreferences("premium", Context.MODE_PRIVATE).edit().putBoolean("subscribed", active).commit()
    Premium.reload(context)
}
