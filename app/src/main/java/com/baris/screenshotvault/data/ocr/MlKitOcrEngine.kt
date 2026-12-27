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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** On-device recognition with the models bundled in the APK. */
class MlKitOcrEngine @Inject constructor(private val store: ImageStore) : OcrEngine {
    /** Kept from one image to the next, so the models are not loaded again for each. */
    private val recognizers = mutableMapOf<OcrScript, TextRecognizer>()

    override suspend fun recognize(uri: String, onRead: (String) -> Unit): String = withContext(Dispatchers.Default) {
        try {
            OcrScript.entries.forEach { recognizers.getOrPut(it) { create(it) } }
            val lines = mutableListOf<OcrLine>()
            fun text() = lines.joinToString("\n") { it.text }
            store.forEachTile(uri) { tile ->
                // ML Kit rejects anything smaller, and nothing that small holds text.
                if (tile.bitmap.width >= MIN_SIDE && tile.bitmap.height >= MIN_SIDE) {
                    val results = recognizers.mapValues { (script, recognizer) ->
                        ensureActive()
                        read(recognizer, script, tile.bitmap)
                    }
                    // Neighbouring tiles overlap; each line is taken from the tile whose own area holds its middle.
                    lines += LineMerger.merge(results)
                        .filter { (it.top + it.bottom) / 2 in tile.keepFrom until tile.keepUntil }
                }
                if (tile.isLast) onRead(text())
            }
            text()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // The failure is recorded per screenshot; the cause is only visible here. No recognised text is logged.
            Log.w("VaultOcr", "Recognition failed", e)
            // The next image starts with fresh recognizers.
            release()
            throw e
        }
    }

    override fun release() {
        recognizers.values.forEach { it.close() }
        recognizers.clear()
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
    }
}
