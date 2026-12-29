package com.baris.screenshotvault

import com.baris.screenshotvault.data.analysis.AnalysisSettings
import com.baris.screenshotvault.data.analysis.Pace
import com.baris.screenshotvault.data.ocr.OcrLine
import com.baris.screenshotvault.data.ocr.OcrScript
import com.baris.screenshotvault.data.ocr.ScriptPlan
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

    private val settings = Settings()
    private var languages = listOf("tr-TR", "en-US")
    private val plan = ScriptPlan(settings) { languages }
    private val others = OcrScript.entries.toSet() - OcrScript.LATIN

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
        assertTrue(plan.further(emptyList()).isEmpty())
    }

    @Test
    fun onlyADoubtfulResultIsLookedAtAgain() {
        assertTrue(plan.further(listOf(line("Toplam 250,00 TL", 0.9f))).isEmpty())
        assertEquals(others, plan.further(listOf(line("Meeting", 0.9f), line("#ELZ", 0.2f), line("9H", 0.3f))))
        assertEquals(others, plan.further(emptyList()))
    }

    @Test
    fun picturesWithoutTextSoonCostNothingExtra() {
        val tries = (1..60).count { plan.further(emptyList()).isNotEmpty() }
        assertTrue("$tries", tries in 8..18)
    }

    @Test
    fun aScriptThatHasTurnedUpStays() {
        plan.learn(listOf(line("서울", 0.9f, OcrScript.KOREAN)))
        assertFalse("two letters can be a mistake", plan.takeFound())
        plan.learn(listOf(line("서울 날씨", 0.9f, OcrScript.KOREAN), line("天气很好", 0.2f, OcrScript.CHINESE)))
        assertEquals(setOf(OcrScript.LATIN, OcrScript.KOREAN), plan.standing())
        assertTrue(plan.takeFound())
        assertFalse(plan.takeFound())
        // The others are still tried when in doubt.
        assertEquals(others - OcrScript.KOREAN, plan.further(emptyList()))
    }
}
