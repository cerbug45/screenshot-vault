package com.baris.screenshotvault

import com.baris.screenshotvault.data.analysis.AnalysisSettings
import com.baris.screenshotvault.data.analysis.Pace
import com.baris.screenshotvault.data.ocr.Doubt
import com.baris.screenshotvault.data.ocr.OcrLine
import com.baris.screenshotvault.data.ocr.OcrScript
import com.baris.screenshotvault.data.ocr.PostponedImages
import com.baris.screenshotvault.data.ocr.ReadOrder
import com.baris.screenshotvault.data.ocr.Reading
import com.baris.screenshotvault.data.ocr.ScriptPlan
import com.baris.screenshotvault.data.ocr.foundScripts
import com.baris.screenshotvault.data.ocr.isGuesswork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptPlanTest {
    private class Settings : AnalysisSettings {
        override var pace = Pace.BALANCED
        override var paused = false
        override var inBackground = false
        override var scripts: Set<OcrScript>? = null
        override var seenScripts = emptySet<OcrScript>()
    }

    private class Later : PostponedImages {
        val uris = mutableListOf<String>()
        override fun add(uri: String) { uris += uri }
        override fun takeAll() = uris.toList().also { uris.clear() }
    }

    private val settings = Settings()
    private val later = Later()
    private var languages = listOf("tr-TR", "en-US")
    private val plan = ScriptPlan(settings, { languages }, later)
    private val others = OcrScript.entries.toSet() - OcrScript.LATIN
    private val title = listOf(OcrLine("Meeting tomorrow", 0, 0, 10, 10, 0.9f, OcrScript.LATIN))

    private fun line(text: String, confidence: Float, script: OcrScript = OcrScript.LATIN) = OcrLine(text, 0, 0, 10, 10, confidence, script)

    private fun read(uri: String = "content://x", doubt: Doubt = Doubt.NONE, found: Set<OcrScript> = emptySet(), isPostponed: Boolean = false): ReadOrder {
        val order = plan.order()
        plan.learn(uri, order, Reading("", found, doubt, tried = false, isPostponed = isPostponed))
        return order
    }

    @Test
    fun oneModelIsEnoughUnlessTheDeviceSpeaksAnotherScript() {
        assertEquals(setOf(OcrScript.LATIN), plan.order().first)
        languages = listOf("ja-JP", "zh-Hant-TW", "de")
        assertEquals(setOf(OcrScript.LATIN, OcrScript.JAPANESE, OcrScript.CHINESE), plan.order().first)
    }

    @Test
    fun whatTheUserChoseIsAllThatIsLookedFor() {
        settings.scripts = setOf(OcrScript.LATIN, OcrScript.KOREAN)
        val order = plan.order()
        assertEquals(settings.scripts, order.first)
        Doubt.entries.forEach { assertEquals(emptySet<OcrScript>(), order.further(it)) }
    }

    @Test
    fun theOthersAreTriedWhereSomethingIsLeftUnread() {
        val order = plan.order()
        assertEquals(emptySet<OcrScript>(), order.further(Doubt.NONE))
        assertEquals(others, order.further(Doubt.UNREAD))
        assertEquals(others, order.further(Doubt.EMPTY))
    }

    @Test
    fun lettersReadWithoutConfidenceAreGuesswork() {
        assertFalse(isGuesswork(title))
        assertTrue(isGuesswork(title + line("#ELZ IIE", 0.2f)))
    }

    @Test
    fun picturesWithoutTextSoonCostNothingExtra() {
        val tries = (1..300).count { read(doubt = Doubt.EMPTY).further(Doubt.EMPTY).isNotEmpty() }
        assertTrue("$tries", tries in 6..22)
    }

    @Test
    fun aScriptNobodyReadsDoesNotSlowEverythingDownForGood() {
        val tries = (1..300).count { read(doubt = Doubt.UNREAD, isPostponed = true).further(Doubt.UNREAD).isNotEmpty() }
        assertTrue("$tries", tries in 6..22)
        assertEquals(300, later.uris.size)
    }

    @Test
    fun aScriptIsOnlyThereIfSeveralOfItsLettersFollowEachOther() {
        assertEquals("two letters can be a mistake", emptySet<OcrScript>(), foundScripts(listOf(line("서울", 0.9f, OcrScript.KOREAN))))
        val icons = listOf("口", "三", "日", "一", "口 中", "二").map { line(it, 0.9f, OcrScript.CHINESE) }
        assertEquals("a row of icons", emptySet<OcrScript>(), foundScripts(icons))
        assertEquals("lines and boxes", emptySet<OcrScript>(), foundScripts(listOf(line("一一一一口", 0.9f, OcrScript.CHINESE))))
        val chat = listOf(line("서울 날씨", 0.9f, OcrScript.KOREAN), line("天气很好", 0.2f, OcrScript.CHINESE))
        assertEquals(setOf(OcrScript.KOREAN), foundScripts(title + chat))
    }

    @Test
    fun aScriptThatHasTurnedUpIsAskedFirstAndBringsBackWhatWaited() {
        read("content://1", Doubt.UNREAD, isPostponed = true)
        assertEquals(emptyList<String>(), plan.takePostponed())
        read(doubt = Doubt.UNREAD, found = setOf(OcrScript.KOREAN))
        assertEquals(setOf(OcrScript.KOREAN), settings.seenScripts)
        assertEquals(listOf("content://1"), plan.takePostponed())
        read("content://2", Doubt.UNREAD, isPostponed = true)
        assertEquals(emptyList<String>(), plan.takePostponed())
        assertEquals(listOf("content://2"), later.uris)
        val order = plan.order()
        assertEquals("not in every image", setOf(OcrScript.LATIN), order.first)
        assertEquals(setOf(OcrScript.KOREAN), order.likely)
        assertEquals(setOf(OcrScript.KOREAN), order.copy(tryUnread = false).further(Doubt.UNREAD))
    }

    @Test
    fun aScriptInManyImagesIsReadInAllOfThemWhileItLasts() {
        repeat(4) { read(doubt = Doubt.UNREAD, found = setOf(OcrScript.KOREAN)) }
        assertEquals(setOf(OcrScript.LATIN, OcrScript.KOREAN), plan.order().first)
        repeat(16) { read() }
        assertEquals(setOf(OcrScript.LATIN), plan.order().first)
        assertEquals(setOf(OcrScript.KOREAN), plan.order().likely)
        // Asked in vain time after time, it goes back among the others.
        repeat(10) { read(doubt = Doubt.UNREAD) }
        assertEquals(others, plan.order().rest)
        read(doubt = Doubt.UNREAD, found = setOf(OcrScript.KOREAN))
        assertEquals(setOf(OcrScript.KOREAN), plan.order().likely)
    }
}
