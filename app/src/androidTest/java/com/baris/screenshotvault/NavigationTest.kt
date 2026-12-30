package com.baris.screenshotvault

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.baris.screenshotvault.data.cloud.CloudAccounts
import com.baris.screenshotvault.feature.home.TAG_HOME
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Launches the real app, so it also exercises the Hilt graph and database opening. */
@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule(order = 0)
    val onboarded = OnboardingDoneRule()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun text(id: Int) = compose.activity.getString(id)
    private fun tap(id: Int) = compose.onNode(hasText(text(id)) and hasClickAction()).performClick()
    // Lists load from the database, so their empty text appears a moment after the tab does.
    private fun shows(id: Int) {
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text(id))).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText(text(id))).assertExists()
    }

    private fun home() {
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(TAG_HOME)).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun openCollections() {
        home()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text(R.string.see_all))).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText(text(R.string.see_all)) and hasClickAction()).performScrollTo().performClick()
    }

    @Test
    fun tabsAndHomeCardsOpenTheirScreens() {
        home()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text(R.string.home_photos))).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText(text(R.string.home_photos)) and hasClickAction()).performScrollTo().performClick()
        shows(R.string.empty_gallery)
        tap(R.string.storage_title)
        shows(R.string.storage_total)
        tap(R.string.nav_home)
        // The tab brings back where Home was; touching it again goes to its first screen.
        tap(R.string.nav_home)
        openCollections()
        shows(R.string.categories)
        tap(R.string.nav_favorites)
        shows(R.string.empty_favorites)
        tap(R.string.nav_home)
        home()
    }

    @Test
    fun theTabOfAnInnerScreenReturnsToItsFirstScreen() {
        openCollections()
        shows(R.string.categories)
        tap(R.string.albums_title)
        shows(R.string.albums_empty)
        tap(R.string.nav_home)
        home()
    }

    @Test
    fun theToolsTabOpensAToolAndReturns() {
        home()
        tap(R.string.tools_title)
        tap(R.string.finance_title)
        tap(R.string.tools_title)
        shows(R.string.reminders_title)
        // Storage has a tab of its own and is not among the tools as well.
        compose.onAllNodes(hasText(text(R.string.storage_title))).assertCountEquals(1)
        tap(R.string.nav_home)
        home()
    }

    @Test
    fun theButtonInTheMiddleAddsImagesOrAFolder() {
        home()
        compose.onNode(hasContentDescription(text(R.string.add_title))).performClick()
        shows(R.string.add_images)
        shows(R.string.add_folder)
    }

    /** Any app can send this address. It leads back to where the user was and connects nothing by itself. */
    @Test
    fun theBrowserComesBackToTheSameScreen() {
        home()
        tap(R.string.tools_title)
        shows(R.string.reminders_title)
        val before = compose.activity
        val resumed = AtomicInteger()
        // Told at once that the activity is in front, and again when it comes back.
        compose.runOnUiThread { before.lifecycle.addObserver(LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) resumed.incrementAndGet() }) }
        val returned = Intent(Intent.ACTION_VIEW, Uri.parse("com.baris.screenshotvault://cloud?code=forged&state=forged"))
        before.applicationContext.startActivity(returned.setPackage(before.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        compose.waitUntil(10_000) { resumed.get() == 2 }
        shows(R.string.reminders_title)
        assertTrue(CloudAccounts(before).all.value.isEmpty())
    }

    @Test
    fun homeSearchShortcutThenHomeTabReturnsHome() {
        home()
        tap(R.string.home_search_hint)
        shows(R.string.empty_search)
        tap(R.string.nav_home)
        home()
    }

    @Test
    fun aLockedToolSaysWhatPremiumIs() {
        home()
        setPremium(false)
        tap(R.string.tools_title)
        // The last of the list, which a small screen does not show at once.
        compose.onNode(hasText(text(R.string.statistics_title)) and hasClickAction()).performScrollTo().performClick()
        shows(R.string.premium_no_ads)
        // Once it is there, the same place shows the tool itself.
        setPremium(true)
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text(R.string.premium_no_ads))).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun settingsAreOneListWithScreensBehindIt() {
        home()
        compose.onNode(hasContentDescription(text(R.string.settings))).performClick()
        tap(R.string.analysis_title)
        shows(R.string.visual_switch)
        // What few people need is there, but not in the way.
        compose.onNode(hasText(text(R.string.scripts_title))).assertDoesNotExist()
        tap(R.string.advanced)
        compose.onNode(hasText(text(R.string.scripts_title))).performScrollTo()
        shows(R.string.scripts_title)
    }
}
