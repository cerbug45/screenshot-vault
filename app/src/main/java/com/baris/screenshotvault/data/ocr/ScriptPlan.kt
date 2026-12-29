package com.baris.screenshotvault.data.ocr

import android.content.Context
import com.baris.screenshotvault.data.analysis.AnalysisSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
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
 * Decides which models look at an image. Unless the user has chosen, every image is read with Latin and the scripts of the
 * device's languages. The other models are only asked where something seems to be left unread: those that have found
 * something before each time, the rest now and then. A script found in many images in a row is read in all of them for as
 * long as that goes on.
 */
@Singleton
class ScriptPlan @Inject constructor(
    private val settings: AnalysisSettings,
    private val languages: DeviceLanguages,
    private val postponed: PostponedImages,
) {
    /** Tries in a row that have led to nothing, for images with something unread in them and for those without any text. */
    private var unread = 0
    private var empty = 0

    /** What was found in the latest images. */
    private val latest = ArrayDeque<Set<OcrScript>>()

    /** How often in a row each model was asked first where text seemed to be left, and had nothing to say. */
    private val misses = mutableMapOf<OcrScript, Int>()
    private var isNew = false

    /** The models the user wants, or Latin and those of the device's languages. */
    fun standing(): Set<OcrScript> = settings.scripts ?: (setOf(OcrScript.LATIN) + languages.tags().mapNotNull(::scriptOf))

    /** For the next image. */
    @Synchronized
    fun order(): ReadOrder {
        val standing = standing()
        if (settings.scripts != null) return ReadOrder(standing)
        // One icon taken for letters, or one image from a trip, must not cost time with every image from then on.
        val seen = settings.seenScripts.filter { it !in standing && (misses[it] ?: 0) < PATIENCE }.toSet()
        val frequent = seen.filter { script -> latest.count { script in it } >= OFTEN }.toSet()
        return ReadOrder(
            first = standing + frequent, likely = seen - frequent, rest = OcrScript.entries.toSet() - standing - seen,
            tryUnread = isDue(unread), tryEmpty = isDue(empty),
        )
    }

    /** At first each time, then less and less often: a script that no model reads must not slow everything down for good. */
    private fun isDue(tries: Int): Boolean = tries < TRIES || (if (tries < MANY) tries % EVERY else tries % RARELY) == 0

    /** Takes note of what came of reading the image at [uri] as [order] says. */
    @Synchronized
    fun learn(uri: String, order: ReadOrder, reading: Reading) {
        if (settings.scripts != null) return
        reading.found.forEach { misses[it] = 0 }
        if (reading.doubt == Doubt.UNREAD) (order.likely - reading.found).forEach { misses[it] = (misses[it] ?: 0) + 1 }
        latest += reading.found
        while (latest.size > LATEST) latest.removeFirst()
        if (reading.found.isEmpty()) when (reading.doubt) {
            Doubt.UNREAD -> unread++
            Doubt.EMPTY -> empty++
            Doubt.NONE -> Unit
        }
        if (reading.isPostponed) postponed.add(uri)
        val new = reading.found - standing() - settings.seenScripts
        if (new.isEmpty()) return
        settings.seenScripts += new
        unread = 0
        isNew = true
    }

    /** Once a new script has turned up, the images that were postponed until then; at any other time none. */
    @Synchronized
    fun takePostponed(): List<String> = if (isNew) postponed.takeAll().also { isNew = false } else emptyList()

    private companion object {
        const val TRIES = 6
        const val EVERY = 8
        const val MANY = 40
        const val RARELY = 30
        const val PATIENCE = 10
        const val LATEST = 16
        const val OFTEN = 4

        fun scriptOf(tag: String): OcrScript? = when (tag.substringBefore('-').substringBefore('_').lowercase()) {
            "zh", "yue" -> OcrScript.CHINESE
            "ja" -> OcrScript.JAPANESE
            "ko" -> OcrScript.KOREAN
            "hi", "mr", "ne", "sa" -> OcrScript.DEVANAGARI
            else -> null
        }
    }
}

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
