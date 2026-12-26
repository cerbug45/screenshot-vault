package com.baris.screenshotvault

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.junit.Test
import org.junit.runner.RunWith

/** Measurements only, printed for the report: time per model and the share of characters lost when shrinking. */
@RunWith(AndroidJUnit4::class)
class OcrBenchmarkTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private class Sample(val script: String, val lines: List<String>, val create: () -> TextRecognizer)

    private val samples = listOf(
        Sample("latin", listOf("Payment received 48213", "Teşekkür ederiz İstanbul")) {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        },
        Sample("chinese", listOf("今天北京天气很好", "请确认订单 臺北車站")) {
            TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        },
        Sample("japanese", listOf("東京でコーヒーを飲みました", "ありがとうございます")) {
            TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
        },
        Sample("korean", listOf("서울 날씨 정보", "감사합니다")) {
            TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        },
        Sample("devanagari", listOf("नमस्ते दुनिया", "आज का मौसम")) {
            TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        },
    )

    @Test
    fun timePerScriptAndScale() {
        for (sample in samples) {
            val uri = textImage(context, "bench-${sample.script}.png", sample.lines, height = 2340)
            val full = BitmapFactory.decodeFile(Uri.parse(uri).path)
            var start = System.currentTimeMillis()
            val recognizer = sample.create()
            Tasks.await(recognizer.process(InputImage.fromBitmap(full, 0)))
            log("${sample.script} cold ${System.currentTimeMillis() - start} ms")
            // 64 px text at full size, so these are about 64, 48, 32 and 22 px.
            for (scale in listOf(1.0, 0.75, 0.5, 0.35)) {
                val bitmap = Bitmap.createScaledBitmap(full, (full.width * scale).toInt(), (full.height * scale).toInt(), true)
                start = System.currentTimeMillis()
                val text = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0))).text
                val time = System.currentTimeMillis() - start
                log("${sample.script} warm scale=$scale ${bitmap.width}x${bitmap.height} $time ms errors=${errors(sample.lines, text)}")
                if (bitmap !== full) bitmap.recycle()
            }
            recognizer.close()
            full.recycle()
        }
    }

    private fun log(message: String) {
        Log.i("OCRREPORT", "BENCH $message")
    }

    /** Edit distance to the expected characters, as "wrong/total", ignoring spaces and line breaks. */
    private fun errors(expected: List<String>, actual: String): String {
        val a = expected.joinToString("").filterNot { it.isWhitespace() }
        val b = actual.filterNot { it.isWhitespace() }
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length) {
                next[j] = minOf(next[j - 1] + 1, row[j] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            row = next
        }
        return "${row[b.length]}/${a.length}"
    }
}
