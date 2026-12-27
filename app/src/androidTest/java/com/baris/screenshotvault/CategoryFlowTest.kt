package com.baris.screenshotvault

import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.di.RepositoryEntryPoint
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.feature.gallery.TAG_CELL
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Import, real OCR, automatic category, then browse to it through the screens. */
@RunWith(AndroidJUnit4::class)
class CategoryFlowTest {
    @get:Rule(order = 0)
    val onboarded = OnboardingDoneRule()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository =
        EntryPointAccessors.fromApplication(context, RepositoryEntryPoint::class.java).screenshotRepository()

    @After
    fun clean() = runBlocking {
        repository.observe(false, SortOrder.NEWEST).first().forEach { repository.delete(it.id) }
    }

    private fun click(id: Int) =
        compose.onNode(hasText(compose.activity.getString(id)) and hasClickAction()).performClick()

    @Test
    fun aReadScreenshotAppearsInItsCategory() {
        val image = textImage(context, "flow-category.png", listOf("Invoice number 4821", "Amount due"))
        runBlocking {
            repository.importImage(image)
            // The emulator needs tens of seconds per image.
            withTimeout(180_000) {
                repository.observeCategoryCounts().first { it[CatalogCategory.RECEIPTS] == 1 }
            }
        }
        compose.onNode(hasText(compose.activity.getString(R.string.see_all)) and hasClickAction()).performScrollTo().performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasText(compose.activity.getString(R.string.category_receipts)))
                .fetchSemanticsNodes().isNotEmpty()
        }
        // Below the tools it may be out of sight on a small screen.
        compose.onNode(hasText(compose.activity.getString(R.string.category_receipts)) and hasClickAction()).performScrollTo().performClick()
        compose.waitUntil(15_000) { compose.onAllNodes(hasTestTag(TAG_CELL)).fetchSemanticsNodes().isNotEmpty() }
    }
}
