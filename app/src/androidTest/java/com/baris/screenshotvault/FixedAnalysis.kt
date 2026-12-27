package com.baris.screenshotvault

import com.baris.screenshotvault.data.analysis.AnalysisSettings
import com.baris.screenshotvault.data.analysis.Pace
import com.baris.screenshotvault.data.ocr.OcrScript

/** Settings of a test, apart from those of the app. */
class FixedAnalysis(override var scripts: Set<OcrScript> = OcrScript.entries.toSet()) : AnalysisSettings {
    override var pace = Pace.BALANCED
    override var paused = false
    override var inBackground = false
}
