package com.baris.screenshotvault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Process
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.ocr.MlKitOcrEngine
import com.baris.screenshotvault.data.ocr.ScriptPlan
import com.baris.screenshotvault.data.ocr.SharedOcrEngine
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import org.junit.runner.RunWith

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

    private fun pin(mask: String, pid: Int = Process.myPid()): String = runCatching {
        val p = ProcessBuilder("taskset", "-ap", mask, "$pid").redirectErrorStream(true).start()
        p.inputStream.bufferedReader().readText().lines().size.toString() + " exit " + p.waitFor()
    }.getOrElse { it.toString() }

    @Test
    fun lab(): Unit = runBlocking {
        val cores = Runtime.getRuntime().availableProcessors()
        log("cores=$cores api=${android.os.Build.VERSION.SDK_INT}")
        val pictures = mapOf("8 lines" to dense("lab8", 8, 44f), "30 lines" to dense("lab30", 30, 36f), "60 lines" to dense("lab60", 60, 28f))
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        fun open(uri: String, scale: Float = 1f): Bitmap {
            val b = BitmapFactory.decodeFile(Uri.parse(uri).path)
            return if (scale == 1f) b else Bitmap.createScaledBitmap(b, (b.width * scale).toInt(), (b.height * scale).toInt(), true)
        }
        fun once(b: Bitmap) = Tasks.await(recognizer.process(InputImage.fromBitmap(b, 0)))
        once(open(pictures.getValue("8 lines")))
        fun time(times: Int, b: Bitmap): String {
            val cpu = Process.getElapsedCpuTime(); val start = System.nanoTime()
            repeat(times) { once(b) }
            val wall = (System.nanoTime() - start) / 1_000_000
            return "wall ${wall / times} cpu ${(Process.getElapsedCpuTime() - cpu) / times} ms"
        }
        for ((name, uri) in pictures) {
            val before = threads()
            val b = open(uri)
            log("one process, $name: ${time(6, b)} chars=${once(b).text.length}")
            val used = threads().map { (id, now) -> now.first to now.second - (before[id]?.second ?: 0) }.filter { it.second >= 50 }.sortedByDescending { it.second }
            log("threads of $name: ${used.take(14)}")
            for (scale in listOf(0.75f, 0.6f, 0.5f)) { val s = open(uri, scale); log("scale $scale $name: ${time(4, s)} chars=${once(s).text.length}") }
        }
        val middle = open(pictures.getValue("30 lines"))
        for (load in 1..cores) {
            val stop = AtomicBoolean()
            val busy = (1..load).map { Thread { var x = 0L; while (!stop.get()) x += System.nanoTime() % 7; if (x == 5L) log("x") }.apply { start() } }
            log("with $load busy threads: ${time(4, middle)}")
            stop.set(true); busy.forEach { it.join() }
        }
        for (load in 1..2) {
            val stop = AtomicBoolean()
            val busy = (1..load).map { Thread { Process.setThreadPriority(10); var x = 0L; while (!stop.get()) x += System.nanoTime() % 7; if (x == 5L) log("x") }.apply { start() } }
            log("with $load busy background threads: ${time(4, middle)}")
            stop.set(true); busy.forEach { it.join() }
        }
        for (mask in listOf("7", "3", "1", "f")) { log("pinned to $mask (${pin(mask)}): ${time(3, middle)}") }
        recognizer.close()

        // The app's own way, with 1 and 2 at once in one process, and in several.
        val uri = pictures.getValue("30 lines")
        val plan = ScriptPlan(FixedAnalysis(), { listOf("tr-TR") }, NothingPostponed)
        val local = MlKitOcrEngine(AndroidImageStore(context), plan)
        suspend fun run(name: String, workers: Int, read: suspend (String) -> String) {
            repeat(workers) { read(uri) }
            val left = AtomicInteger(8)
            val start = System.nanoTime()
            (1..workers).map { async(Dispatchers.Default) { while (left.getAndDecrement() > 0) read(uri) } }.awaitAll()
            log("$name: ${(System.nanoTime() - start) / 8_000_000} ms per image")
        }
        run("in the app, 1 at once", 1) { local.recognize(it) }
        run("in the app, 2 at once", 2) { local.recognize(it) }
        local.release()
        val shared = SharedOcrEngine(context, local, plan)
        run("1 reader", 1) { shared.recognize(it) }
        run("2 readers", 2) { shared.recognize(it) }
        val readers = context.getSystemService(android.app.ActivityManager::class.java).runningAppProcesses.filter { ":reader" in it.processName }
        if (cores >= 4) {
            readers.forEachIndexed { index, it -> log("pin ${it.processName} ${pin(if (index == 0) "3" else "c", it.pid)}") }
            run("2 readers on 2 cores each", 2) { shared.recognize(it) }
        }
        shared.release()
    }
}
