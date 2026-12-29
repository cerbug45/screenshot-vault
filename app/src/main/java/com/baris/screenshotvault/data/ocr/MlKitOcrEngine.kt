package com.baris.screenshotvault.data.ocr

import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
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
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** On-device recognition with the models bundled in the APK. */
class MlKitOcrEngine @Inject constructor(private val store: ImageStore, private val plan: ScriptPlan) : OcrEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Guarded by [lock]. The recognizers are kept from one image to the next, so the models are not loaded again for each.
    private val lock = Any()
    private val recognizers = mutableMapOf<OcrScript, TextRecognizer>()
    private var users = 0
    private var outdated = false
    private var idle: Job? = null

    override fun takeWorthRereading(): List<String> = plan.takePostponed()

    override suspend fun recognize(uri: String, onRead: (String) -> Unit): String = withContext(Dispatchers.Default) {
        enter()
        var failed = true
        try {
            val lines = mutableListOf<OcrLine>()
            var isPostponed = false
            fun text() = lines.joinToString("\n") { it.text }
            store.forEachTile(uri) { tile ->
                // ML Kit rejects anything smaller, and nothing that small holds text.
                if (tile.bitmap.width >= MIN_SIDE && tile.bitmap.height >= MIN_SIDE && !tile.bitmap.isBlank()) {
                    // Neighbouring tiles overlap; each line is taken from the tile whose own area holds its middle.
                    lines += read(tile.bitmap) { isPostponed = true }
                        .filter { (it.top + it.bottom) / 2 in tile.keepFrom until tile.keepUntil }
                }
                if (tile.isLast) onRead(text())
            }
            failed = false
            if (isPostponed) plan.postpone(uri)
            text()
        } catch (e: CancellationException) {
            failed = false
            throw e
        } catch (e: Throwable) {
            // The failure is recorded per screenshot; the cause is only visible here. No recognised text is logged.
            Log.w("VaultOcr", "Recognition failed", e)
            throw e
        } finally {
            leave(failed)
        }
    }

    override suspend fun words(picture: Bitmap): List<List<WordBox>> = withContext(Dispatchers.Default) {
        enter()
        var failed = true
        try {
            // A long picture is read in overlapping parts, like everywhere else, or its letters would be too small.
            val step = PART - PART_OVERLAP
            val lines = (0 until picture.height step step).takeWhile { it == 0 || it + PART_OVERLAP < picture.height }.flatMap { top ->
                val height = minOf(PART, picture.height - top)
                val isWhole = top == 0 && height == picture.height
                val part = if (isWhole) picture else Bitmap.createBitmap(picture, 0, top, picture.width, height)
                try {
                    val from = if (top == 0) 0 else PART_OVERLAP / 2
                    val until = if (top + height >= picture.height) height else height - PART_OVERLAP / 2
                    if (part.width < MIN_SIDE || part.height < MIN_SIDE) emptyList()
                    else read(part).filter { (it.top + it.bottom) / 2 in from until until }
                        .map { line -> line.words.map { it.copy(top = it.top + top, bottom = it.bottom + top) } }
                } finally {
                    if (part !== picture) part.recycle()
                }
            }
            failed = false
            lines.filter { it.isNotEmpty() }
        } catch (e: CancellationException) {
            failed = false
            throw e
        } finally {
            leave(failed)
            rest()
        }
    }

    /** The models take turns: they share one queue inside ML Kit, so asking them all at once would not be faster. */
    private suspend fun read(bitmap: Bitmap, onPostponed: () -> Unit = {}): List<OcrLine> {
        val results = plan.standing().associateWith { read(it, bitmap) }
        val lines = LineMerger.merge(results)
        val further = plan.further(lines) { hasUnread(bitmap, lines) }
        if (further.isPostponed) onPostponed()
        if (further.models.isEmpty()) return lines
        return LineMerger.merge(results + further.models.associateWith { read(it, bitmap) }).also(plan::learn)
    }

    /** Takes a few milliseconds, against seconds for the models it saves. */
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

    override fun release() = synchronized(lock) {
        idle?.cancel()
        if (users == 0) close() else outdated = true
    }

    override fun rest() = synchronized(lock) {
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
        addOnSuccessListener { continuation.resume(it) }
        addOnFailureListener { continuation.resumeWithException(it) }
        addOnCanceledListener { continuation.resumeWithException(IllegalStateException("Recognition was cancelled")) }
    }

    private companion object {
        const val MIN_SIDE = 32
        const val PART = 2_800
        const val PART_OVERLAP = 240

        /** Longer than it takes from one work to the next. */
        const val IDLE_MS = 30_000L
    }
}
