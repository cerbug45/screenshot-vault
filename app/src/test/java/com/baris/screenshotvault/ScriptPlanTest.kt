package com.baris.screenshotvault

import com.baris.screenshotvault.data.analysis.AnalysisSettings
import com.baris.screenshotvault.data.analysis.Pace
import com.baris.screenshotvault.data.ocr.OcrLine
import com.baris.screenshotvault.data.ocr.OcrScript
import com.baris.screenshotvault.data.ocr.PostponedImages
import com.baris.screenshotvault.data.ocr.ScriptPlan
import org.junit.Assert.assertEquals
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

    @Test
    fun oneModelIsEnoughUnlessTheDeviceSpeaksAnotherScript() {
        assertEquals(setOf(OcrScript.LATIN), plan.standing())
        languages = listOf("ja-JP", "zh-Hant-TW", "de")
        assertEquals(setOf(OcrScript.LATIN, OcrScript.JAPANESE, OcrScript.CHINESE), plan.standing())
    }

    @Test
    fun whatTheUserChoseIsAllThatIsLookedFor() {
        settings.scripts = setOf(OcrScript.LATIN, OcrScript.KOREAN)
        assertEquals(settings.scripts, plan.standing())
        val further = plan.further(emptyList()) { true }
        assertTrue(further.models.isEmpty() && !further.isPostponed)
    }

    @Test
    fun theOthersAreTriedWhereSomethingIsLeftUnread() {
        assertTrue(plan.further(title) { false }.models.isEmpty())
        assertEquals("letters the model says nothing about", others, plan.further(title) { true }.models)
        assertEquals("guesswork", others, plan.further(title + line("#ELZ IIE", 0.2f)) { false }.models)
        assertEquals("nothing at all", others, plan.further(emptyList()) { false }.models)
    }

    @Test
    fun picturesWithoutTextSoonCostNothingExtra() {
        val tries = (1..60).map { plan.further(emptyList()) { false } }
        assertTrue("${tries.count { it.models.isNotEmpty() }}", tries.count { it.models.isNotEmpty() } in 8..18)
        assertTrue("nothing seems to be left in them", tries.none { it.isPostponed })
    }

    @Test
    fun aScriptNobodyReadsDoesNotSlowEverythingDownForGood() {
        val tries = (1..60).map { plan.further(title) { true } }
        assertTrue(tries.count { it.models.isNotEmpty() } in 8..18)
        assertTrue("the others wait", tries.all { it.models.isNotEmpty() != it.isPostponed })
    }

    @Test
    fun aScriptThatHasTurnedUpStaysAndBringsBackWhatWaited() {
        plan.postpone("content://1")
        plan.learn(listOf(line("서울", 0.9f, OcrScript.KOREAN)))
        assertEquals("two letters can be a mistake", emptyList<String>(), plan.takePostponed())
        plan.learn(listOf(line("서울 날씨", 0.9f, OcrScript.KOREAN), line("天气很好", 0.2f, OcrScript.CHINESE)))
        assertEquals(setOf(OcrScript.LATIN, OcrScript.KOREAN), plan.standing())
        assertEquals(listOf("content://1"), plan.takePostponed())
        plan.postpone("content://2")
        assertEquals(emptyList<String>(), plan.takePostponed())
        assertEquals(listOf("content://2"), later.uris)
        assertEquals(others - OcrScript.KOREAN, plan.further(title) { true }.models)
    }
}
