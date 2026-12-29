package com.baris.screenshotvault.data.ocr

import android.content.Context
import com.baris.screenshotvault.data.analysis.AnalysisSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.lang.Character.UnicodeScript
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** The languages the user has set on the device, as BCP 47 tags. */
fun interface DeviceLanguages {
    fun tags(): List<String>
}

/** The addresses of images that seem to hold more text than was read. */
interface PostponedImages {
    fun add(uri: String)
    fun takeAll(): List<String>
}

/**
 * Decides which models look at an image. Every model searches the whole picture for itself, so five of them take five times
 * as long as one. Unless the user has chosen, Latin is read, the scripts of the device's languages, and any that have
 * turned up before. The other models are only tried where something seems to be left unread.
 */
@Singleton
class ScriptPlan @Inject constructor(
    private val settings: AnalysisSettings,
    private val languages: DeviceLanguages,
    private val postponed: PostponedImages,
) {
    /** What the [standing] models leave open: [models] to try as well, or a doubt that has to wait. */
    class Further(val models: Set<OcrScript>, val isPostponed: Boolean)

    /** Tries in a row that have led to nothing, for images with something unread in them and for those without any text. */
    private val fruitless = AtomicInteger()
    private val empty = AtomicInteger()
    private val found = AtomicBoolean()

    /** The models every image is read with. */
    fun standing(): Set<OcrScript> =
        settings.scripts ?: (setOf(OcrScript.LATIN) + languages.tags().mapNotNull(::scriptOf) + settings.seenScripts)

    /**
     * What to do after the [standing] models have read [lines]. [looksUnread] tells whether there seems to be text where
     * none was read: a model says nothing about letters it does not know. Once a few tries in a row have led to nothing,
     * as with a script that no model reads, only some images are tried and the others noted for later.
     */
    fun further(lines: List<OcrLine>, looksUnread: () -> Boolean): Further {
        val rest = if (settings.scripts == null) OcrScript.entries.toSet() - standing() else emptySet()
        if (rest.isEmpty()) return nothing
        if (isGuesswork(lines) || looksUnread()) return if (fruitless.isDue()) Further(rest, false) else Further(emptySet(), true)
        // Most pictures without text really have none.
        return if (lines.isEmpty() && empty.isDue()) Further(rest, false) else nothing
    }

    private fun AtomicInteger.isDue(): Boolean = getAndIncrement().let { it < TRIES || it % EVERY == 0 }

    /** Takes note of what the [further] models have contributed to [lines]. */
    fun learn(lines: List<OcrLine>) {
        val new = lines.filter { it.script != OcrScript.LATIN && it.confidence >= SURE }.groupBy { it.script }
            .filterValues { of -> of.sumOf { it.ownLetters() } >= MIN_LETTERS }.keys - standing()
        if (new.isEmpty()) return
        settings.seenScripts += new
        fruitless.set(0)
        found.set(true)
    }

    fun postpone(uri: String) = postponed.add(uri)

    /** Once a new script has turned up, the images that were postponed until then; at any other time none. */
    fun takePostponed(): List<String> = if (found.getAndSet(false)) postponed.takeAll() else emptyList()

    private companion object {
        val nothing = Further(emptySet(), false)
        const val TRIES = 8
        const val EVERY = 6
        const val SURE = 0.5f
        const val MIN_LETTERS = 4
        const val GUESS = 0.5f
        const val GUESSED_SHARE = 0.3f

        fun scriptOf(tag: String): OcrScript? = when (tag.substringBefore('-').substringBefore('_').lowercase()) {
            "zh", "yue" -> OcrScript.CHINESE
            "ja" -> OcrScript.JAPANESE
            "ko" -> OcrScript.KOREAN
            "hi", "mr", "ne", "sa" -> OcrScript.DEVANAGARI
            else -> null
        }

        /** A good part of it is what a model makes of letters it does not know. */
        fun isGuesswork(lines: List<OcrLine>): Boolean {
            val all = lines.sumOf { it.text.length }
            return all > 0 && lines.filter { it.confidence < GUESS }.sumOf { it.text.length } >= all * GUESSED_SHARE
        }
    }
}

/** How many of its letters are in the script of the model that has read it. */
internal fun OcrLine.ownLetters(): Int = text.codePoints().filter { Character.isLetter(it) && UnicodeScript.of(it) in script.scripts }.count().toInt()

/** One address in each line of a file, so that adding one is cheap. */
class PostponedFile @Inject constructor(@ApplicationContext context: Context) : PostponedImages {
    private val file = File(context.filesDir, "postponed.txt")

    @Synchronized
    override fun add(uri: String) {
        try {
            if (file.length() < MOST_BYTES) file.appendText(uri + "\n")
        } catch (_: IOException) {
            // The image then only gets its second look when the user asks for one.
        }
    }

    @Synchronized
    override fun takeAll(): List<String> = try {
        file.readLines().distinct().filter { it.isNotEmpty() }.also { file.delete() }
    } catch (_: IOException) {
        emptyList()
    }

    private companion object {
        const val MOST_BYTES = 1_000_000L
    }
}
