package com.baris.screenshotvault

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingTest {
    @get:Rule(order = 0)
    val firstStart = OnboardingDoneRule(done = false)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun text(id: Int) = compose.activity.getString(id)

    @Test
    fun skippingOpensHomeAndSettingsIsReachable() {
        compose.onNodeWithText(text(R.string.intro_skip)).performClick()
        compose.onNodeWithText(text(R.string.home_tagline)).assertExists()
        compose.onNodeWithText(text(R.string.settings)).performClick()
        compose.onNodeWithText(text(R.string.theme_dark)).performClick()
        compose.onNodeWithText(text(R.string.settings_privacy)).assertExists()
    }
}
