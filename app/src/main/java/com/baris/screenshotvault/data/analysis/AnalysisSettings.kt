package com.baris.screenshotvault.data.analysis

import android.content.Context
import com.baris.screenshotvault.data.ocr.OcrScript
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** How much of the device analysis may use. SAVING only works while the device is charging. Stored by name. */
enum class Pace { SAVING, BALANCED, FAST }

/** What the user has decided about analysis. Survives restarts, so that what was stopped stays stopped. */
interface AnalysisSettings {
    var pace: Pace
    var paused: Boolean

    /** Keep working while the app is not open, with a notification that says so. */
    var inBackground: Boolean

    /** The scripts to look for. Latin is always among them; each further one makes reading an image take longer. */
    var scripts: Set<OcrScript>
}

class PrefsAnalysisSettings @Inject constructor(@ApplicationContext context: Context) : AnalysisSettings {
    private val store = context.getSharedPreferences("analysis", Context.MODE_PRIVATE)

    override var pace: Pace
        get() = Pace.entries.firstOrNull { it.name == store.getString("pace", null) } ?: Pace.BALANCED
        set(value) {
            store.edit().putString("pace", value.name).commit()
        }

    override var paused: Boolean
        get() = store.getBoolean("paused", false)
        set(value) {
            store.edit().putBoolean("paused", value).commit()
        }

    override var inBackground: Boolean
        get() = store.getBoolean("inBackground", false)
        set(value) {
            store.edit().putBoolean("inBackground", value).commit()
        }

    override var scripts: Set<OcrScript>
        get() {
            val stored = store.getString("scripts", null)?.split(',') ?: return OcrScript.entries.toSet()
            return OcrScript.entries.filter { it == OcrScript.LATIN || it.name in stored }.toSet()
        }
        set(value) {
            store.edit().putString("scripts", (value + OcrScript.LATIN).joinToString(",") { it.name }).commit()
        }
}
