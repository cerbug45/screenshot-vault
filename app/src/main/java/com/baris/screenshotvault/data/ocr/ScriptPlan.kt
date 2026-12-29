package com.baris.screenshotvault.data.ocr

import com.baris.screenshotvault.data.analysis.AnalysisSettings
import java.lang.Character.UnicodeScript
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** The languages the user has set on the device, as BCP 47 tags. */
fun interface DeviceLanguages {
    fun tags(): List<String>
}

/**
 * Decides which models look at an image. Every model searches the whole picture for itself, so five of them take five times
 * as long as one. Unless the user has chosen, Latin is read, the scripts of the device's languages, and any that have
 * turned up before. The other models are only tried where the result leaves a doubt.
 */
@Singleton
class ScriptPlan @Inject constructor(private val settings: AnalysisSettings, private val languages: DeviceLanguages) {
    private val fruitless = AtomicInteger()
    private val found = AtomicBoolean()

    /** The models every image is read with. */
    fun standing(): Set<OcrScript> =
        settings.scripts ?: (setOf(OcrScript.LATIN) + languages.tags().mapNotNull(::scriptOf) + settings.seenScripts)

    /**
     * The models to try as well, after the [standing] ones have read [lines]. Pictures without any text are common, so once
     * a few tries in a row have led to nothing, only some of them are tried.
     */
    fun further(lines: List<OcrLine>): Set<OcrScript> {
        if (settings.scripts != null || !isDoubtful(lines)) return emptySet()
        val rest = OcrScript.entries.toSet() - standing()
        if (rest.isEmpty()) return rest
        val tries = fruitless.getAndIncrement()
        return if (tries < TRIES || tries % EVERY == 0) rest else emptySet()
    }

    /** Takes note of what the [further] models have contributed to [lines]. */
    fun learn(lines: List<OcrLine>) {
        val new = lines.filter { it.script != OcrScript.LATIN && it.confidence >= SURE }.groupBy { it.script }
            .filterValues { of -> of.sumOf { it.ownLetters() } >= MIN_LETTERS }.keys - standing()
        if (new.isEmpty()) return
        settings.seenScripts += new
        fruitless.set(0)
        found.set(true)
    }

    /** True once after a new script has turned up: images in which no text was found may have some after all. */
    fun takeFound(): Boolean = found.getAndSet(false)

    private companion object {
        const val TRIES = 8
        const val EVERY = 6
        const val SURE = 0.5f
        const val MIN_LETTERS = 4
        const val DOUBT = 0.5f
        const val DOUBTFUL_SHARE = 0.3f

        fun scriptOf(tag: String): OcrScript? = when (tag.substringBefore('-').substringBefore('_').lowercase()) {
            "zh", "yue" -> OcrScript.CHINESE
            "ja" -> OcrScript.JAPANESE
            "ko" -> OcrScript.KOREAN
            "hi", "mr", "ne", "sa" -> OcrScript.DEVANAGARI
            else -> null
        }

        /** Nothing found, or a good part of it is what a model makes of letters it does not know. */
        fun isDoubtful(lines: List<OcrLine>): Boolean {
            val all = lines.sumOf { it.text.length }
            return all == 0 || lines.filter { it.confidence < DOUBT }.sumOf { it.text.length } >= all * DOUBTFUL_SHARE
        }
    }
}

/** How many of its letters are in the script of the model that has read it. */
internal fun OcrLine.ownLetters(): Int = text.codePoints().filter { Character.isLetter(it) && UnicodeScript.of(it) in script.scripts }.count().toInt()
