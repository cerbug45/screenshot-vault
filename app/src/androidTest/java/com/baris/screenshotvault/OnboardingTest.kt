package com.baris.screenshotvault

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import com.baris.screenshotvault.feature.home.TAG_HOME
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
    fun theButtonLeadsThroughEveryPage() {
        compose.onNodeWithText(text(R.string.intro_import_title)).assertExists()
        compose.onNodeWithText(text(R.string.intro_next)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.intro_search_title)).assertExists()
        compose.onNodeWithText(text(R.string.intro_next)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.intro_order_title)).assertExists()
        compose.onNodeWithText(text(R.string.intro_next)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.intro_private_title)).assertExists()
        compose.onNodeWithText(text(R.string.intro_start)).performClick()
        compose.onNodeWithTag(TAG_HOME).assertExists()
    }

    @Test
    fun skippingOpensHomeAndSettingsIsReachable() {
        compose.onNodeWithText(text(R.string.intro_skip)).performClick()
        compose.onNodeWithTag(TAG_HOME).assertExists()
        compose.onNode(hasContentDescription(text(R.string.settings))).performClick()
        compose.onNodeWithText(text(R.string.theme_dark)).performClick()
        compose.onNodeWithText(text(R.string.settings_privacy)).assertExists()
    }
}
