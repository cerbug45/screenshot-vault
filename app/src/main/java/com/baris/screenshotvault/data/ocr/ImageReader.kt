package com.baris.screenshotvault.data.ocr

import android.graphics.Bitmap
import com.baris.screenshotvault.core.insight.WordBox
import com.baris.screenshotvault.core.vision.Area
import com.baris.screenshotvault.core.vision.UnreadText
import com.baris.screenshotvault.data.image.ImageStore
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * On-device recognition with the models bundled in the APK, in the process it is created in. ML Kit reads one picture after
 * the other in each process, however many it is given.
 */
class ImageReader(private val store: ImageStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Guarded by [lock]. The recognizers are kept from one image to the next, so the models are not loaded again for each.
    private val lock = Any()
    private val recognizers = mutableMapOf<OcrScript, TextRecognizer>()
    private var users = 0
    private var outdated = false
    private var idle: Job? = null

    /** [onRead] gets the result as soon as the last part has been read, see [OcrEngine.recognize]. */
    suspend fun read(uri: String, order: ReadOrder, onRead: (Reading) -> Unit = {}): Reading = use {
        val lines = mutableListOf<OcrLine>()
        val found = mutableSetOf<OcrScript>()
        var doubt = Doubt.NONE
        var tried = false
        var isPostponed = false
        fun reading() = Reading(lines.joinToString("\n") { it.text }, found.toSet(), doubt, tried, isPostponed && !tried)
        store.forEachTile(uri) { tile ->
            // ML Kit rejects anything smaller, and nothing that small holds text.
            if (tile.bitmap.width >= MIN_SIDE && tile.bitmap.height >= MIN_SIDE && !tile.bitmap.isBlank()) {
                val first = order.first.associateWith { read(it, tile.bitmap) }
                var merged = LineMerger.merge(first)
                val left = doubtAbout(merged, order, tile.bitmap)
                if (left > doubt) doubt = left
                // In a long picture the rare models are asked once: what they miss in one part they will miss in the next.
                val further = order.further(left) - if (tried && found.isEmpty()) order.rest else emptySet()
                if (further.isNotEmpty()) {
                    merged = LineMerger.merge(first + further.associateWith { read(it, tile.bitmap) })
                    if (further.any { it in order.rest }) tried = true
                }
                val new = foundScripts(merged)
                found += new
                if (left == Doubt.UNREAD && new.isEmpty() && order.rest.isNotEmpty()) isPostponed = true
                // Neighbouring tiles overlap; each line is taken from the tile whose own area holds its middle.
                lines += merged.filter { (it.top + it.bottom) / 2 in tile.keepFrom until tile.keepUntil }
            }
            if (tile.isLast) onRead(reading())
        }
        reading()
    }

    /** The words in [picture] line by line, with where they stand. */
    suspend fun words(picture: Bitmap, order: ReadOrder): List<List<WordBox>> = try {
        use {
            // A long picture is read in overlapping parts, like everywhere else, or its letters would be too small.
            val step = PART - PART_OVERLAP
            (0 until picture.height step step).takeWhile { it == 0 || it + PART_OVERLAP < picture.height }.flatMap { top ->
                val height = minOf(PART, picture.height - top)
                val isWhole = top == 0 && height == picture.height
                val part = if (isWhole) picture else Bitmap.createBitmap(picture, 0, top, picture.width, height)
                try {
                    val from = if (top == 0) 0 else PART_OVERLAP / 2
                    val until = if (top + height >= picture.height) height else height - PART_OVERLAP / 2
                    if (part.width < MIN_SIDE || part.height < MIN_SIDE) emptyList()
                    else lines(part, order).filter { (it.top + it.bottom) / 2 in from until until }
                        .map { line -> line.words.map { it.copy(top = it.top + top, bottom = it.bottom + top) } }
                } finally {
                    if (part !== picture) part.recycle()
                }
            }.filter { it.isNotEmpty() }
        }
    } finally {
        rest()
    }

    private suspend fun lines(bitmap: Bitmap, order: ReadOrder): List<OcrLine> {
        val first = order.first.associateWith { read(it, bitmap) }
        val merged = LineMerger.merge(first)
        val further = order.further(doubtAbout(merged, order, bitmap))
        return if (further.isEmpty()) merged else LineMerger.merge(first + further.associateWith { read(it, bitmap) })
    }

    private suspend fun <T> use(block: suspend () -> T): T = withContext(Dispatchers.Default) {
        enter()
        var failed = true
        try {
            block().also { failed = false }
        } catch (e: CancellationException) {
            failed = false
            throw e
        } finally {
            leave(failed)
        }
    }

    private fun doubtAbout(lines: List<OcrLine>, order: ReadOrder, bitmap: Bitmap): Doubt = when {
        order.likely.isEmpty() && order.rest.isEmpty() -> Doubt.NONE
        isGuesswork(lines) || hasUnread(bitmap, lines) -> Doubt.UNREAD
        lines.isEmpty() -> Doubt.EMPTY
        else -> Doubt.NONE
    }

    /** A model says nothing about letters it does not know. Takes a few milliseconds, against many times that for the models it saves. */
    private fun hasUnread(bitmap: Bitmap, lines: List<OcrLine>): Boolean {
        val scale = minOf(1f, UnreadText.WIDTH.toFloat() / minOf(bitmap.width, bitmap.height))
        val width = (bitmap.width * scale).toInt()
        val height = (bitmap.height * scale).toInt()
        val small = Bitmap.createScaledBitmap(bitmap, width, height, true)
        val pixels = IntArray(width * height)
        small.getPixels(pixels, 0, width, 0, 0, width, height)
        if (small !== bitmap) small.recycle()
        for (at in pixels.indices) {
            val pixel = pixels[at]
            pixels[at] = ((pixel shr 16 and 255) * 299 + (pixel shr 8 and 255) * 587 + (pixel and 255) * 114) / 1000
        }
        return UnreadText.isThere(
            pixels, width, height,
            lines.map { Area((it.left * scale).toInt(), (it.top * scale).toInt(), (it.right * scale).toInt() + 1, (it.bottom * scale).toInt() + 1) },
        )
    }

    /** One colour all over. Most of these are the margins of long screenshots. */
    private fun Bitmap.isBlank(): Boolean {
        val row = IntArray(width)
        val first = getPixel(0, 0)
        return (0 until height).all { y ->
            getPixels(row, 0, width, 0, y, width, 1)
            row.all { it == first }
        }
    }

    private fun enter(): Unit = synchronized(lock) {
        idle?.cancel()
        if (outdated && users == 0) close()
        users++
    }

    /** After a failure the recognizers are not used again, but another image may still be busy with them. */
    private fun leave(failed: Boolean) = synchronized(lock) {
        users--
        if (failed) outdated = true
        if (outdated && users == 0) close()
    }

    /** Frees what is kept between images. */
    fun release() = synchronized(lock) {
        idle?.cancel()
        if (users == 0) close() else outdated = true
    }

    /** What is kept stays for a while and is freed if no image comes. */
    fun rest() = synchronized(lock) {
        idle?.cancel()
        idle = scope.launch {
            delay(IDLE_MS)
            release()
        }
    }

    private fun close() {
        recognizers.values.forEach { it.close() }
        recognizers.clear()
        outdated = false
    }

    private fun create(script: OcrScript): TextRecognizer = TextRecognition.getClient(
        when (script) {
            OcrScript.LATIN -> TextRecognizerOptions.DEFAULT_OPTIONS
            OcrScript.CHINESE -> ChineseTextRecognizerOptions.Builder().build()
            OcrScript.JAPANESE -> JapaneseTextRecognizerOptions.Builder().build()
            OcrScript.KOREAN -> KoreanTextRecognizerOptions.Builder().build()
            OcrScript.DEVANAGARI -> DevanagariTextRecognizerOptions.Builder().build()
        },
    )

    private suspend fun read(script: OcrScript, bitmap: Bitmap): List<OcrLine> =
        synchronized(lock) { recognizers.getOrPut(script) { create(script) } }.process(InputImage.fromBitmap(bitmap, 0)).await().textBlocks.flatMap { it.lines }.map { line ->
            val box = line.boundingBox
            OcrLine(
                line.text, box?.left ?: 0, box?.top ?: 0, box?.right ?: 0, box?.bottom ?: 0, line.confidence, script,
                line.elements.mapNotNull { word -> word.boundingBox?.let { WordBox(word.text, it.left, it.top, it.right, it.bottom) } },
            )
        }

    // Not cancellable on purpose: the bitmap must stay alive until ML Kit is done with it.
    private suspend fun <T> Task<T>.await(): T = suspendCoroutine { continuation ->
        addOnSuccessListener(DIRECT) { continuation.resume(it) }
        addOnFailureListener(DIRECT) { continuation.resumeWithException(it) }
        addOnCanceledListener(DIRECT) { continuation.resumeWithException(IllegalStateException("Recognition was cancelled")) }
    }

    private companion object {
        const val MIN_SIDE = 32
        const val PART = 2_800
        const val PART_OVERLAP = 240

        /** Longer than it takes from one work to the next. */
        const val IDLE_MS = 30_000L

        /** Without it every result would wait for its turn on the main thread, behind the drawing of the screen. */
        val DIRECT = java.util.concurrent.Executor { it.run() }
    }
}
