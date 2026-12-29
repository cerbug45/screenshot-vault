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

    /** The scripts the user wants looked for, always with Latin, or null to leave it to the app. */
    var scripts: Set<OcrScript>?

    /** The scripts that have turned up in the user's images by themselves. */
    var seenScripts: Set<OcrScript>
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
        get() = store.getBoolean("inBackground", true)
        set(value) {
            store.edit().putBoolean("inBackground", value).commit()
        }

    override var scripts: Set<OcrScript>?
        get() = stored("scripts")?.plus(OcrScript.LATIN)
        set(value) = store("scripts", value?.plus(OcrScript.LATIN))

    override var seenScripts: Set<OcrScript>
        // Under a new name: earlier versions noted scripts here that were only icons.
        get() = stored("foundScripts").orEmpty()
        set(value) = store("foundScripts", value)

    private fun stored(key: String): Set<OcrScript>? =
        store.getString(key, null)?.split(',')?.let { names -> OcrScript.entries.filter { it.name in names }.toSet() }

    private fun store(key: String, scripts: Set<OcrScript>?) {
        store.edit().putString(key, scripts?.joinToString(",") { it.name }).commit()
    }
}
