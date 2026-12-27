package com.baris.screenshotvault

import androidx.compose.ui.test.performScrollTo
import android.graphics.Color
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.di.RepositoryEntryPoint
import com.baris.screenshotvault.domain.model.ImportResult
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

/** Import, browse, rotate, favorite and delete in the real app. */
@RunWith(AndroidJUnit4::class)
class GalleryFlowTest {
    @get:Rule(order = 0)
    val onboarded = OnboardingDoneRule()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository =
        EntryPointAccessors.fromApplication(context, RepositoryEntryPoint::class.java).screenshotRepository()

    private suspend fun all() = repository.observe(false, SortOrder.NEWEST).first()

    @After
    fun clean() = runBlocking { all().forEach { repository.delete(it.id) } }

    private fun text(id: Int) = compose.activity.getString(id)
    private fun await(matcher: SemanticsMatcher) =
        compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    private fun button(id: Int) = hasText(text(id)) and hasClickAction()
    private fun tap(matcher: SemanticsMatcher) {
        await(matcher)
        compose.onNode(matcher).performClick()
    }

    @Test
    fun importedImageCanBeFavoritedAndDeleted() {
        val image = testImage(context, "flow.png", Color.MAGENTA)
        runBlocking {
            assertEquals(ImportResult.Imported, repository.importImage(image))
            assertEquals(ImportResult.Duplicate, repository.importImage(image))
        }

        await(button(R.string.home_photos))
        compose.onNode(button(R.string.home_photos)).performScrollTo().performClick()
        await(hasContentDescription(text(R.string.import_images)))
        tap(hasTestTag(TAG_CELL))
        await(button(R.string.favorite))
        compose.activityRule.scenario.recreate()

        await(button(R.string.favorite))
        compose.onNode(button(R.string.favorite)).performClick()
        await(button(R.string.unfavorite))
        assertEquals(true, runBlocking { all().single().isFavorite })

        compose.onNode(button(R.string.delete)).performClick()
        tap(button(R.string.delete_confirm))

        await(hasText(text(R.string.empty_gallery)))
        assertEquals(0, runBlocking { all().size })
    }
}
