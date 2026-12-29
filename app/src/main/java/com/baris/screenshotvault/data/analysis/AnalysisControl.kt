package com.baris.screenshotvault.data.analysis

import com.baris.screenshotvault.data.ocr.OcrScheduler
import com.baris.screenshotvault.data.ocr.OcrScript
import com.baris.screenshotvault.data.vision.VisualScheduler
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AnalysisChoices(val pace: Pace, val paused: Boolean, val inBackground: Boolean, val scripts: Set<OcrScript>?)

/** Where the user steers analysis. A change takes effect at once: running work stops and starts again with it. */
@Singleton
class AnalysisControl @Inject constructor(
    private val settings: AnalysisSettings,
    private val texts: OcrScheduler,
    private val pictures: VisualScheduler,
) {
    private fun current() = AnalysisChoices(settings.pace, settings.paused, settings.inBackground, settings.scripts)

    private val mutableChoices = MutableStateFlow(current())
    val choices = mutableChoices.asStateFlow()

    /** An image that is being read goes back into the queue; nothing that was found is lost. */
    fun pause() = change(restart = false) {
        paused = true
        texts.cancel()
        pictures.cancel()
    }

    fun resume() = change { paused = false }

    /** Starts the queue afresh, which also drops any waiting time the system or a hot device has added. */
    fun restart() = change { }

    fun setPace(pace: Pace) = change { this.pace = pace }

    fun setInBackground(value: Boolean) = change { inBackground = value }

    /** Only counts for images that have not been read yet. Null leaves it to the app. */
    fun setScripts(scripts: Set<OcrScript>?) = change { this.scripts = scripts }

    private fun change(restart: Boolean = true, action: AnalysisSettings.() -> Unit) {
        settings.action()
        mutableChoices.value = current()
        if (!restart || settings.paused) return
        texts.cancel()
        pictures.cancel()
        // Once the texts are done, this asks for the pictures as well.
        texts.schedule()
    }
}
