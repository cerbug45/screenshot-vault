package com.baris.screenshotvault

import com.baris.screenshotvault.data.analysis.AnalysisSettings
import com.baris.screenshotvault.data.analysis.Pace
import com.baris.screenshotvault.data.ocr.OcrScript
import com.baris.screenshotvault.data.ocr.PostponedImages

/** Settings of a test, apart from those of the app. */
class FixedAnalysis(override var scripts: Set<OcrScript>? = null) : AnalysisSettings {
    override var seenScripts = emptySet<OcrScript>()
    override var pace = Pace.BALANCED
    override var paused = false
    override var inBackground = false
}

object NothingPostponed : PostponedImages {
    override fun add(uri: String) = Unit
    override fun takeAll() = emptyList<String>()
}
