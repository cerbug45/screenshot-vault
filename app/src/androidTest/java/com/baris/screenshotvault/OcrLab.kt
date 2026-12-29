package com.baris.screenshotvault

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.settings.AppPrefs
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.ocr.OcrEngine
import com.baris.screenshotvault.data.ocr.OcrProcessor
import com.baris.screenshotvault.di.AnalysisEntryPoint
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.TextRecognizerOptionsInterface
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

private object Thin : TextRecognizerOptionsInterface {
    override fun getLoggingEventId() = 24306
    override fun getLoggingLanguageOption() = 1
    override fun getConfigLabel() = "taser_tflite_gocrlatin_mbv2_scriptid_aksara_layout_gcn_mobile"
    override fun getLanguageHint() = "en"
    override fun getLoggingLibraryName() = "play-services-mlkit-text-recognition"
    override fun getLoggingLibraryNameForOptionalModule() = "optional-module-text-latin"
    override fun getModuleId() = "com.google.android.gms.vision.ocr"
    override fun getExecutor(): Executor? = null
    override fun getIsThickClient() = false
}

@RunWith(AndroidJUnit4::class)
class OcrLab {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(message: String) { Log.i("OCRREPORT", "LAB $message") }

    private fun dense(name: String, lines: Int, size: Float): String {
        val bitmap = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap); canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = size }
        repeat(lines) { canvas.drawText("Sipariş $it hazırlanıyor, toplam tutar ${it * 37},50 TL kargo", 40f, 100f + it * (2200f / lines), paint) }
        val file = File(context.cacheDir, "$name.png"); file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file).toString()
    }

    private fun threads(): Map<String, Pair<String, Long>> = File("/proc/self/task").listFiles().orEmpty().mapNotNull { task ->
        runCatching {
            val stat = File(task, "stat").readText()
            val name = stat.substringAfter('(').substringBeforeLast(')')
            val rest = stat.substringAfterLast(") ").split(' ')
            task.name to (name to (rest[11].toLong() + rest[12].toLong()) * 10)
        }.getOrNull()
    }.toMap()

    private fun used(before: Map<String, Pair<String, Long>>) = threads().map { (id, now) -> now.first to now.second - (before[id]?.second ?: 0) }
        .groupBy({ it.first.trimEnd { c -> c.isDigit() || c == '-' } }, { it.second }).mapValues { it.value.sum() }.filterValues { it >= 30 }.entries.sortedByDescending { it.value }.take(12)

    private val text = (0 until 40).joinToString("\n") { "Sipariş $it hazırlanıyor, toplam tutar ${it * 37},50 TL kargo takip no 48${it}213 teslimat 12.0${it % 9 + 1}.2026" }

    /** What everything around recognition costs: an engine that takes no time, the app's own database, and the app open or not. */
    @Test
    fun pipeline(): Unit = runBlocking {
        AppPrefs(context).onboardingDone = true
        val entry = EntryPointAccessors.fromApplication(context.applicationContext, AnalysisEntryPoint::class.java)
        val dao = entry.database().screenshotDao()
        val uri = dense("pipe", 30, 36f)
        suspend fun add(from: Int, count: Int, status: String) = repeat(count) {
            dao.insert(imageRow("l", (from + it).toLong()).copy(id = 0, uri = "$uri?$from-$it", ocrStatus = status, extractedText = if (status == "COMPLETED") text else "", classifierVersion = if (status == "COMPLETED") 99 else 0))
        }
        val waits = AtomicLong(); val asked = AtomicLong()
        val main = Handler(Looper.getMainLooper())
        val instant = object : OcrEngine {
            override suspend fun recognize(uri: String, onRead: (String) -> Unit): String {
                val start = System.nanoTime()
                main.post { waits.addAndGet(System.nanoTime() - start); asked.incrementAndGet() }
                return text.also(onRead)
            }
        }
        var next = 0
        add(next, 2_000, "COMPLETED"); next += 2_000
        for (open in listOf(false, true)) {
            if (open) {
                context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                delay(5_000)
            }
            add(next, 200, "PENDING"); next += 200
            delay(3_000)
            waits.set(0); asked.set(0)
            val before = threads(); val cpu = Process.getElapsedCpuTime(); val start = System.nanoTime()
            OcrProcessor(dao, instant, entry.gate()).run(200)
            val wall = (System.nanoTime() - start) / 1_000_000
            log("pipeline, app open=$open, 2000 images there: ${wall / 200.0} ms per image, cpu ${(Process.getElapsedCpuTime() - cpu) / 200.0} ms, main thread answers after ${waits.get() / 1_000_000.0 / asked.get().coerceAtLeast(1)} ms")
            log("  threads (ms in all): ${used(before)}")
            delay(4_000)
            log("  and what went on for 4 s after it: ${used(before)}")
        }
    }

    @Test
    fun parts(): Unit = runBlocking {
        val uri = dense("lab30", 30, 36f)
        val store = AndroidImageStore(context)
        repeat(3) { store.forEachTile(uri) { } }
        val start = System.nanoTime(); repeat(10) { store.forEachTile(uri) { } }
        log("opening an image: ${(System.nanoTime() - start) / 10_000_000} ms")
        val b = BitmapFactory.decodeFile(Uri.parse(uri).path)
        fun time(name: String, recognizer: TextRecognizer, times: Int = 5) {
            fun once() = Tasks.await(recognizer.process(InputImage.fromBitmap(b, 0)), 120, TimeUnit.SECONDS)
            val first = once()
            val cpu = Process.getElapsedCpuTime(); val at = System.nanoTime()
            repeat(times) { once() }
            log("$name: wall ${(System.nanoTime() - at) / 1_000_000 / times} cpu ${(Process.getElapsedCpuTime() - cpu) / times} ms chars=${first.text.length}")
        }
        time("bundled", TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS))
        val thin = TextRecognition.getClient(Thin)
        var error = ""
        for (i in 1..30) {
            try { time("play services", thin); error = ""; break } catch (e: Throwable) { error = e.cause?.toString() ?: e.toString(); delay(6_000) }
        }
        if (error.isNotEmpty()) log("play services: $error")
    }
}
