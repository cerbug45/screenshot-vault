package com.baris.screenshotvault

import android.util.Log
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.ocr.MlKitOcrEngine
import com.baris.screenshotvault.data.ocr.OcrEngine
import com.baris.screenshotvault.data.ocr.OcrProcessor
import com.baris.screenshotvault.data.ocr.OcrScript
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

private const val IMAGES = 12

@RunWith(AndroidJUnit4::class)
class OcrSpeedBench {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun compare() = runBlocking {
        val images = (1..IMAGES).map { index ->
            textImage(context, "speed-$index.png", (1..14).map { "Fatura no ${index * 1000 + it} toplam ${it * 37},50 TL" }, height = 2340)
        }
        val store = AndroidImageStore(context)
        var start = System.currentTimeMillis()
        images.forEach { store.forEachTile(it) { } }
        log("cores=${Runtime.getRuntime().availableProcessors()} decode only ${(System.currentTimeMillis() - start) / IMAGES} ms per image")
        // scripts, workers, models at once
        val latin = setOf(OcrScript.LATIN)
        val all = OcrScript.entries.toSet()
        val configs = listOf(
            Triple(latin, 1, 1), Triple(latin, 2, 4),
            Triple(all, 1, 1), Triple(all, 1, 2), Triple(all, 1, 5),
            Triple(all, 2, 4), Triple(all, 2, 10), Triple(all, 3, 15), Triple(all, 4, 20),
        )
        // Twice, to see how much the numbers move on their own.
        repeat(2) { round ->
            for ((scripts, workers, permits) in configs) {
                val database = Room.inMemoryDatabaseBuilder<VaultDatabase>(context).setDriver(BundledSQLiteDriver()).build()
                images.forEach { database.screenshotDao().insert(imageRow("bench", 1).copy(uri = it, contentHash = it)) }
                val real = MlKitOcrEngine(store, FixedAnalysis(scripts))
                real.recognize(images[0])
                val engine = object : OcrEngine by real {
                    override fun prepare(parallel: Int) = real.prepare(permits)
                    override fun release() = real.release()
                    override fun rest() = real.release()
                }
                start = System.currentTimeMillis()
                OcrProcessor(database.screenshotDao(), engine, HeavyWorkGate(database.importDao())).run(IMAGES, { workers })
                val time = System.currentTimeMillis() - start
                val done = database.screenshotDao().ocrCounts().completed
                log("round=$round scripts=${scripts.size} workers=$workers models=$permits ${time / IMAGES} ms per image done=$done")
                database.close()
            }
        }
    }

    private fun log(message: String) {
        Log.i("OCRSPEED", "BENCH $message")
    }
}
