package com.baris.screenshotvault

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.core.vision.Likeness
import com.baris.screenshotvault.core.vision.Prints
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.vision.ComparisonFiles
import com.baris.screenshotvault.data.vision.PrintProcessor
import com.baris.screenshotvault.data.vision.SimilarFinder
import java.io.File
import java.util.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The whole way from files to groups, with the platform's own decoder. */
@RunWith(AndroidJUnit4::class)
class PrintDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder<VaultDatabase>(context).setDriver(BundledSQLiteDriver()).build()
    private val insights = database.insightDao()
    private val store = AndroidImageStore(context)

    @After
    fun close() = database.close()

    private fun page(seed: Long): Bitmap {
        val bitmap = Bitmap.createBitmap(1080, 2160, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val random = Random(seed)
        repeat(60) {
            val x = random.nextInt(800).toFloat()
            val y = random.nextInt(2100).toFloat()
            val paint = Paint().apply { color = 0xFF000000.toInt() or random.nextInt(0xFFFFFF) }
            canvas.drawRect(x, y, x + 100 + random.nextInt(400), y + 40 + random.nextInt(90), paint)
        }
        return bitmap
    }

    private suspend fun add(name: String, bitmap: Bitmap, format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG): Long {
        val file = File(context.cacheDir, name).apply { outputStream().use { bitmap.compress(format, 40, it) } }
        return database.screenshotDao().insert(
            imageRow(name, size = file.length(), width = bitmap.width, height = bitmap.height).copy(uri = Uri.fromFile(file).toString()),
        )
    }

    @Test
    fun copiesAndCropsOfAFileAreFound() = runBlocking {
        val original = page(1)
        val whole = add("print-whole.png", original)
        val small = add("print-small.jpg", Bitmap.createScaledBitmap(original, 480, 960, true), Bitmap.CompressFormat.JPEG)
        val crop = add("print-crop.png", Bitmap.createBitmap(original, 0, 130, 1080, 1900))
        val other = add("print-other.png", page(2))
        val gone = database.screenshotDao().insert(imageRow("gone").copy(uri = "file:///does/not/exist.png"))

        val processor = PrintProcessor(insights, store, HeavyWorkGate(database.importDao()))
        assertFalse(processor.run(10))
        assertEquals(0, insights.observeUnprintedCount(Prints.VERSION).first())
        val rows = insights.observeStored().first()
        assertNull(rows.single { it.id == gone }.hash)

        val folder = File(context.cacheDir, "comparison-test").apply { deleteRecursively() }
        val finder = SimilarFinder(store, ComparisonFiles(folder))
        while (finder.look(rows)) Unit
        val group = finder.known(rows).single()
        // Another start of the app finds the same without opening an image.
        assertEquals(group, SimilarFinder(store, ComparisonFiles(folder)).known(rows).single())
        assertEquals(whole, group.images.first().id)
        assertEquals(mapOf(small to Likeness.COPY, crop to Likeness.CROP), group.images.drop(1).map { it.id }.zip(group.likeness).toMap())
        assertFalse(group.images.any { it.id == other })
    }
}
