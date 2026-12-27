package com.baris.screenshotvault.data.ocr

import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import android.graphics.Bitmap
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
import com.baris.screenshotvault.data.analysis.AnalysisSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** On-device recognition with the models bundled in the APK. */
class MlKitOcrEngine @Inject constructor(private val store: ImageStore, private val settings: AnalysisSettings) : OcrEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var permits = Semaphore(1)

    // Guarded by [lock]. The recognizers are kept from one image to the next, so the models are not loaded again for each.
    private val lock = Any()
    private val recognizers = mutableMapOf<OcrScript, TextRecognizer>()
    private var users = 0
    private var outdated = false
    private var idle: Job? = null

    override fun prepare(parallel: Int) {
        permits = Semaphore(parallel)
    }

    override suspend fun recognize(uri: String, onRead: (String) -> Unit): String = withContext(Dispatchers.Default) {
        val active = enter()
        var failed = true
        try {
            val limit = permits
            val lines = mutableListOf<OcrLine>()
            fun text() = lines.joinToString("\n") { it.text }
            store.forEachTile(uri) { tile ->
                // ML Kit rejects anything smaller, and nothing that small holds text.
                if (tile.bitmap.width >= MIN_SIDE && tile.bitmap.height >= MIN_SIDE) {
                    // Every model has its own queue, so they can look at the same picture side by side. The scope only ends
                    // once all of them are done with the bitmap, even if one fails or the work is stopped.
                    val results = coroutineScope {
                        active.map { (script, recognizer) -> async { script to limit.withPermit { read(recognizer, script, tile.bitmap) } } }.awaitAll()
                    }.toMap()
                    // Neighbouring tiles overlap; each line is taken from the tile whose own area holds its middle.
                    lines += LineMerger.merge(results)
                        .filter { (it.top + it.bottom) / 2 in tile.keepFrom until tile.keepUntil }
                }
                if (tile.isLast) onRead(text())
            }
            failed = false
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

    private fun enter(): Map<OcrScript, TextRecognizer> = synchronized(lock) {
        idle?.cancel()
        if (outdated && users == 0) close()
        val active = settings.scripts.associateWith { recognizers.getOrPut(it) { create(it) } }
        users++
        active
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

    private suspend fun read(recognizer: TextRecognizer, script: OcrScript, bitmap: Bitmap): List<OcrLine> =
        recognizer.process(InputImage.fromBitmap(bitmap, 0)).await().textBlocks.flatMap { it.lines }.map { line ->
            val box = line.boundingBox
            OcrLine(
                line.text, box?.left ?: 0, box?.top ?: 0, box?.right ?: 0, box?.bottom ?: 0, line.confidence, script,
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

        /** Longer than it takes from one work to the next. */
        const val IDLE_MS = 30_000L
    }
}
