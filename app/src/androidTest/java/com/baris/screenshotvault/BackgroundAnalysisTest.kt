package com.baris.screenshotvault

import com.baris.screenshotvault.domain.model.Screenshot
import kotlinx.coroutines.flow.map
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.di.AnalysisEntryPoint
import com.baris.screenshotvault.di.RepositoryEntryPoint
import com.baris.screenshotvault.domain.model.OcrStatus
import com.baris.screenshotvault.domain.model.SortOrder
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The app's own work, with real recognition. The app is open, so Android allows the notification. */
@RunWith(AndroidJUnit4::class)
class BackgroundAnalysisTest {
    @get:Rule(order = 0)
    val firstStart = OnboardingDoneRule(done = true)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val control = EntryPointAccessors.fromApplication(context, AnalysisEntryPoint::class.java).analysisControl()
    private val repository = EntryPointAccessors.fromApplication(context, RepositoryEntryPoint::class.java).screenshotRepository()

    /** Only those of this test, should another one have left something behind. */
    private fun List<Screenshot>.own() = filter { it.displayName.startsWith("background-") }

    private suspend fun all() = repository.observe(false, SortOrder.NEWEST).first().own()

    @After
    fun clean() = runBlocking {
        control.resume()
        control.setInBackground(false)
        all().forEach { repository.delete(it.id) }
    }

    private suspend fun add(name: String) = repeat(3) { repository.importImage(textImage(context, "background-$name$it.png", listOf("Background $name $it"))) }

    private suspend fun awaitTexts() = withTimeout(240_000) {
        repository.observe(false, SortOrder.NEWEST).map { it.own() }.first { images -> images.size == 3 && images.all { it.ocrStatus == OcrStatus.COMPLETED } }
    }

    /** Would bring the app down if the manifest did not declare the kind of work, which Android 14 and later insist on. */
    @Test
    fun withTheNotificationItRunsToTheEnd() = runBlocking {
        control.setInBackground(true)
        add("shown")
        // The list itself does not carry the texts.
        awaitTexts().forEach { assertTrue("ackground" in repository.observeById(it.id).first()!!.text) }
    }

    @Test
    fun pausedWorkWaitsUntilItIsResumed() = runBlocking {
        control.pause()
        add("paused")
        delay(3_000)
        assertTrue(all().all { it.ocrStatus == OcrStatus.PENDING })
        control.resume()
        assertTrue(awaitTexts().isNotEmpty())
    }
}
