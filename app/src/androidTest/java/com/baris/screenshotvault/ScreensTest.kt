package com.baris.screenshotvault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.feature.gallery.TAG_CELL
import com.baris.screenshotvault.feature.home.TAG_HOME
import com.baris.screenshotvault.di.RepositoryEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

/** Walks through the main screens in Turkish and leaves a picture of each, so that a change of the interface can be looked at. */
@RunWith(AndroidJUnit4::class)
class ScreensTest {
    @get:Rule(order = 0)
    val onboarded = OnboardingDoneRule()

    @get:Rule(order = 1)
    val turkish = object : ExternalResource() {
        override fun before() { if (Build.VERSION.SDK_INT >= 33) shell("cmd locale set-app-locales $APP --locales tr") }
        override fun after() { if (Build.VERSION.SDK_INT >= 33) shell("cmd locale set-app-locales $APP") }
    }

    @get:Rule(order = 2)
    val compose = createAndroidComposeRule<MainActivity>()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository = EntryPointAccessors.fromApplication(context, RepositoryEntryPoint::class.java).screenshotRepository()

    @Before
    fun once() {
        assumeTrue("One size and version is enough to look at", Build.VERSION.SDK_INT >= 33)
        shell("mkdir -p $DIR")
    }

    @After
    fun clean() = runBlocking { repository.observe(false, SortOrder.NEWEST).first().forEach { repository.delete(it.id) } }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    private fun picture(name: String) {
        compose.waitForIdle()
        Thread.sleep(800) // Images fade in outside of what the test can wait for.
        shell("screencap -p $DIR/$name.png")
    }

    /** For a screen that does not let itself be photographed. */
    private fun drawing(name: String) {
        compose.waitForIdle()
        val file = File(context.getExternalFilesDir(null), "$name.png")
        compose.runOnUiThread {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        shell("cp ${file.path} $DIR/$name.png")
        file.delete()
    }

    private fun text(id: Int) = compose.activity.getString(id)
    private fun tap(matcher: SemanticsMatcher) {
        compose.waitUntil(20_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(matcher).onFirst().performClick()
    }
    private fun tap(id: Int) = tap(hasText(text(id)) and hasClickAction())

    /** The user's messenger next to the other ways, or all ways behind one button where there is no messenger. */
    private val send get() = (hasText(text(R.string.send_title)) or hasText(text(R.string.send_more))) and hasClickAction()

    @Test
    fun mainScreens() {
        runBlocking {
            listOf(
                "receipt" to listOf("MIGROS", "Fiş No 0042", "12.03.2026 14:22", "Ekmek 12,50", "Süt 38,90", "KDV 4,10", "TOPLAM 51,40 TL"),
                "flight" to listOf("BİNİŞ KARTI", "Uçuş TK2408", "IST - AYT", "21.04.2026", "Kapı 12  Koltuk 14A"),
                "bank" to listOf("Para transferi", "Alıcı Ayşe Kaya", "IBAN DE89 3704 0044 0532 0130 00", "Tutar 1.250,00 TL", "Dekont No 88213"),
                "recipe" to listOf("Mercimek çorbası tarifi", "Malzemeler", "2 su bardağı mercimek", "1 yemek kaşığı salça", "20 dakika pişirin"),
            ).forEach { (name, lines) -> repository.importImage(textImage(context, "screens-$name.png", lines, height = 1_600)) }
            withTimeout(240_000) { repository.observeOcrProgress().first { it.total == 4 && it.waiting == 0 } }
        }
        compose.waitUntil(20_000) { compose.onAllNodes(hasTestTag(TAG_HOME)).fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(3_000) // Categories follow the texts a moment later.
        picture("1-home")
        compose.onNode(hasText(text(R.string.home_photos)) and hasClickAction()).performScrollTo().performClick()
        compose.waitUntil(20_000) { compose.onAllNodes(hasTestTag(TAG_CELL)).fetchSemanticsNodes().isNotEmpty() }
        picture("2-gallery")
        // The bank transfer: newest first, so the second one.
        compose.onAllNodes(hasTestTag(TAG_CELL))[1].performClick()
        compose.waitUntil(20_000) { compose.onAllNodes(send).fetchSemanticsNodes().isNotEmpty() }
        picture("3-detail")
        compose.onNode(hasText(text(R.string.tags_title))).performScrollTo()
        picture("4-detail-below")
        tap(hasText(text(R.string.cloud_action)) and hasClickAction())
        picture("5-cloud")
        shell("input keyevent KEYCODE_BACK")
        Thread.sleep(1_000)
        tap(send)
        picture("5-share")
        tap(R.string.share_safe)
        compose.waitUntil(120_000) { compose.onAllNodes(hasText("IBAN") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        drawing("6-safe-share")
        tap(hasContentDescription(text(R.string.back)))
        setPremium(false)
        tap(send)
        tap(R.string.share_safe)
        picture("6-premium")
        tap(hasContentDescription(text(R.string.back)))
        tap(hasContentDescription(text(R.string.back)))
        tap(R.string.tools_title)
        picture("7-tools")
        tap(R.string.storage_title)
        compose.waitUntil(20_000) { compose.onAllNodes(hasText(text(R.string.storage_categories))).fetchSemanticsNodes().isNotEmpty() }
        picture("8-storage")
        tap(R.string.nav_home)
        tap(R.string.nav_home)
        tap(hasContentDescription(text(R.string.add_title)))
        picture("11-add")
        shell("input keyevent KEYCODE_BACK")
        Thread.sleep(1_000)
        tap(R.string.home_search_hint)
        picture("12-search")
        tap(hasContentDescription(text(R.string.back)))
        tap(hasContentDescription(text(R.string.settings)))
        picture("9-settings")
        tap(R.string.analysis_title)
        tap(R.string.advanced)
        picture("10-analysis")
    }

    private companion object {
        const val APP = "com.baris.screenshotvault"
        const val DIR = "/data/local/tmp/screens"
    }
}
