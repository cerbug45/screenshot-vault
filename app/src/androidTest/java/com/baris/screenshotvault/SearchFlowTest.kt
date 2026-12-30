package com.baris.screenshotvault

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.di.RepositoryEntryPoint
import com.baris.screenshotvault.domain.model.ImportResult
import com.baris.screenshotvault.domain.model.OcrStatus
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.feature.gallery.TAG_CELL
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Import, wait for the real background job, search, open the result, delete. */
@RunWith(AndroidJUnit4::class)
class SearchFlowTest {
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

    private fun await(matcher: SemanticsMatcher) =
        compose.waitUntil(15_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun importedScreenshotIsFoundByItsContentAndOpens() {
        val image = textImage(context, "flow-search.png", listOf("Boarding pass", "Gate B42"))
        runBlocking {
            assertEquals(ImportResult.Imported, repository.importImage(image))
            withTimeout(90_000) { repository.observeOcrProgress().first { it.total == 1 && it.completed == 1 } }
            assertEquals(OcrStatus.COMPLETED, all().single().ocrStatus)
        }

        compose.onNode(hasText(compose.activity.getString(R.string.home_search_hint)) and hasClickAction()).performClick()
        await(hasSetTextAction())
        compose.onNode(hasSetTextAction()).performTextInput("boarding gate")
        await(hasTestTag(TAG_CELL))
        compose.onNode(hasTestTag(TAG_CELL)).performClick()

        await(hasText(compose.activity.getString(R.string.ocr_copy)))
        await(hasText("Gate B42", substring = true, ignoreCase = true))

        runBlocking {
            repository.delete(all().single().id)
            assertEquals(0, repository.search("boarding", 10).first().size)
        }
    }
}
