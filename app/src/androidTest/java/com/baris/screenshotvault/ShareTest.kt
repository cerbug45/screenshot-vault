package com.baris.screenshotvault

import android.content.Context
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.core.insight.Redactor
import com.baris.screenshotvault.core.insight.SensitiveKind
import com.baris.screenshotvault.core.share.Outbox
import com.baris.screenshotvault.data.export.Exporter
import com.baris.screenshotvault.data.export.ReportTable
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.ocr.MlKitOcrEngine
import com.baris.screenshotvault.data.ocr.ScriptPlan
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What leaves the app: covered pictures, copies without a place, and PDFs that other programs can open. */
@RunWith(AndroidJUnit4::class)
class ShareTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = AndroidImageStore(context)
    private val engine = MlKitOcrEngine(store, ScriptPlan(FixedAnalysis(), { listOf("tr-TR") }, NothingPostponed))
    private val database = Room.inMemoryDatabaseBuilder<VaultDatabase>(context).setDriver(BundledSQLiteDriver()).build()
    private val exporter = Exporter(context, store, database.screenshotDao())

    @After
    fun close() {
        engine.release()
        database.close()
        Outbox.clear(context, age = 0)
    }

    private fun add(uri: String, name: String, width: Int = 1080, height: Int = 600) = runBlocking {
        database.screenshotDao().insert(imageRow(name, width = width, height = height).copy(uri = uri))
    }

    @Test
    fun whatIsCoveredCannotBeReadInTheSharedPicture() = runBlocking {
        val uri = textImage(context, "safe.png", listOf("Order number 4821", "DE89 3704 0044 0532 0130 00", "Total 250,00"))
        val picture = store.picture(uri, 8_000_000)
        val lines = engine.words(picture)
        val found = Redactor.find(lines)
        assertEquals(setOf(SensitiveKind.IBAN), found.keys)

        val shared = exporter.covered(picture, Redactor.masks(lines, found.values.flatten().toSet()), "safe.png", isPhoto = false)
        val text = engine.recognize(Uri.fromFile(shared).toString())
        assertTrue(text, "4821" in text && "250" in text)
        assertFalse(text, "3704" in text || "0532" in text || "DE89" in text)
        // The picture on screen is still whole, so that something can be uncovered again.
        assertTrue("3704" in engine.words(picture).flatten().joinToString(" ") { it.text })
    }

    @Test
    fun aSharedPhotoDoesNotTellWhereItWasTaken() = runBlocking {
        val uri = textImage(context, "place.jpg", listOf("Hello"), rotate = 90)
        val source = File(checkNotNull(Uri.parse(uri).path))
        ExifInterface(source).apply {
            setLatLong(41.0, 29.0)
            saveAttributes()
        }
        assertNotNull(ExifInterface(source).latLong)
        val copy = exporter.copies(listOf(add(uri, "place.jpg"))).single()
        assertNull(ExifInterface(copy).latLong)
        assertEquals("the way it is turned stays", ExifInterface.ORIENTATION_ROTATE_90, ExifInterface(copy).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
        assertNotNull("the original is left alone", ExifInterface(source).latLong)
    }

    private fun <T> open(file: File, use: (PdfRenderer) -> T): T =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use(use) }

    @Test
    fun imagesBecomeAPdfAndALongOneSeveralPages() = runBlocking {
        val short = add(testImage(context, "page.png", Color.RED, 300, 500), "page.png", 300, 500)
        val long = add(testImage(context, "long.png", Color.BLUE, 300, 1_500), "long.png", 300, 1_500)
        open(exporter.pdf(listOf(short, long), "two")) { pdf ->
            assertEquals(1 + 4, pdf.pageCount)
            pdf.openPage(0).use { page ->
                assertEquals(595, page.width)
                val bitmap = android.graphics.Bitmap.createBitmap(595, 842, android.graphics.Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val middle = bitmap.getPixel(297, 420)
                assertTrue("red $middle", Color.red(middle) > 200 && Color.blue(middle) < 60)
            }
        }
    }

    @Test
    fun aReportHoldsItsTableAndItsReceipts() = runBlocking {
        val receipt = add(testImage(context, "receipt.png", Color.GREEN, 300, 500), "receipt.png", 300, 500)
        val rows = (1..40).map { listOf("01.03.2026", "Market $it", "Food", "1,00", "10,00") }
        val file = exporter.report(ReportTable("Report", "March 2026", listOf("400,00"), listOf("Date", "Shop", "Kind", "Tax", "Total"), rows), listOf(receipt), "report")
        assertEquals(3, open(file) { it.pageCount })
    }

    @Test
    fun onlyTheOutboxIsOpenToOtherApps() {
        val file = Outbox.newFile(context, "a.txt").apply { writeText("a") }
        val uri = Outbox.uriOf(context, file)
        assertEquals("a", context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
        val outside = File(context.filesDir, "outside.txt").apply { writeText("x") }
        assertTrue(runCatching { Outbox.uriOf(context, outside) }.isFailure)
        outside.delete()
        Outbox.clear(context)
        assertTrue("another app may still be sending it", file.exists())
        Outbox.clear(context, age = 0)
        assertFalse(file.exists())
    }
}
