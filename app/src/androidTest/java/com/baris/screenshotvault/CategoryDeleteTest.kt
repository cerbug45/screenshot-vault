package com.baris.screenshotvault

import android.graphics.Color
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.di.RepositoryEntryPoint
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.feature.gallery.TAG_CELL
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Removes some and then all images of a category, the way a user does. */
@RunWith(AndroidJUnit4::class)
class CategoryDeleteTest {
    @get:Rule(order = 0)
    val onboarded = OnboardingDoneRule()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository = EntryPointAccessors.fromApplication(context, RepositoryEntryPoint::class.java).screenshotRepository()

    private suspend fun all() = repository.observe(false, SortOrder.NEWEST).first()

    @After
    fun clean() = runBlocking { all().forEach { repository.delete(it.id) } }

    private fun text(id: Int) = compose.activity.getString(id)
    private fun tap(matcher: SemanticsMatcher) {
        compose.waitUntil(15_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(matcher).onFirst().performClick()
    }
    private fun tap(id: Int) = tap(hasText(text(id)) and hasClickAction())
    private fun waitForCells(count: Int) = compose.waitUntil(15_000) { compose.onAllNodesWithTag(TAG_CELL).fetchSemanticsNodes().size == count }

    @Test
    fun someAndThenAllImagesOfACategoryAreRemoved() {
        runBlocking {
            listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW).forEachIndexed { index, color -> repository.importImage(testImage(context, "category-$index.png", color)) }
            all().take(3).forEach { repository.setCategory(it.id, CatalogCategory.SHOPPING) }
        }
        tap(R.string.see_all)
        val category = hasText(text(R.string.category_shopping)) and hasClickAction()
        compose.waitUntil(15_000) { compose.onAllNodes(category).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(category).performScrollTo().performClick()
        waitForCells(3)

        tap(R.string.select)
        compose.onAllNodesWithTag(TAG_CELL).onFirst().performClick()
        tap(R.string.delete)
        tap(R.string.delete_confirm)
        waitForCells(2)
        assertEquals(3, runBlocking { all().size })

        tap(hasContentDescription(text(R.string.more)))
        tap(R.string.delete_all)
        tap(R.string.delete_confirm)
        compose.waitUntil(15_000) { compose.onAllNodes(hasText(text(R.string.empty_category))).fetchSemanticsNodes().isNotEmpty() }
        // What is filed elsewhere stays.
        assertEquals(1, runBlocking { all().size })
    }
}
