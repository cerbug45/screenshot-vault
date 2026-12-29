package com.baris.screenshotvault.data.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.exifinterface.media.ExifInterface
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.export.JpegPdf
import com.baris.screenshotvault.core.insight.WordBox
import com.baris.screenshotvault.core.share.Outbox
import com.baris.screenshotvault.data.image.ImageStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** A table for a report. The last two columns are amounts and stand on the right. */
class ReportTable(val title: String, val subtitle: String, val totals: List<String>, val header: List<String>, val rows: List<List<String>>)

/** Makes files out of the archive for other apps. They are copies in the [Outbox]; nothing in the archive changes. */
class Exporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: ImageStore,
    private val dao: ScreenshotDao,
) {
    /** The images as they are, but without the place where a photo was taken. */
    suspend fun copies(ids: Collection<Long>): List<File> = withContext(Dispatchers.IO) {
        ids.take(MOST_IMAGES).mapNotNull { dao.findById(it) }.map { row ->
            coroutineContext.ensureActive()
            val file = Outbox.newFile(context, row.displayName)
            store.read(row.uri) { from -> file.outputStream().use(from::copyTo) }
            if (forgetPlace(file)) return@map file
            // It cannot be taken out of this kind of file, so the picture is written anew.
            file.delete()
            Outbox.newFile(context, row.displayName.substringBeforeLast('.') + ".jpg").also { new ->
                val picture = store.picture(row.uri, LONG_PIXELS)
                new.writeBytes(picture.jpeg())
                picture.recycle()
            }
        }
    }

    /** False if the place is still in it. */
    private fun forgetPlace(file: File): Boolean {
        val exif = try {
            ExifInterface(file)
        } catch (_: Exception) {
            return true // A kind of file that cannot hold any.
        }
        if (placeTags.none { exif.getAttribute(it) != null }) return true
        placeTags.forEach { exif.setAttribute(it, null) }
        return try {
            exif.saveAttributes()
            true
        } catch (_: IOException) {
            false
        }
    }

    /** One page for each image; a long screenshot goes over several. */
    suspend fun pdf(ids: Collection<Long>, name: String): File = write(name) { pdf -> ids.take(MOST_IMAGES).forEach { add(pdf, it) } }

    /** The table and behind it the images of the documents in it. */
    suspend fun report(table: ReportTable, ids: Collection<Long>, name: String): File = write(name) { pdf ->
        table.rows.chunked(ROWS).ifEmpty { listOf(emptyList()) }.forEachIndexed { index, rows ->
            val page = drawPage(table, rows, index)
            pdf.page(page.jpeg(), page.width, page.height, margin = 0f)
            page.recycle()
        }
        ids.take(MOST_IMAGES).forEach { add(pdf, it) }
    }

    fun text(content: String, name: String): File = Outbox.newFile(context, name).apply { writeText(content) }

    /** [picture] with [areas] painted over, written anew: nothing of what is covered is in the file, nor who took it and where. */
    suspend fun covered(picture: Bitmap, areas: List<WordBox>, name: String, isPhoto: Boolean): File = withContext(Dispatchers.Default) {
        val copy = picture.copy(Bitmap.Config.ARGB_8888, true)
        val black = Paint().apply { color = Color.BLACK }
        val canvas = Canvas(copy)
        areas.forEach { canvas.drawRect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat(), black) }
        Outbox.newFile(context, name.substringBeforeLast('.') + if (isPhoto) ".jpg" else ".png").also { file ->
            file.outputStream().use { copy.compress(if (isPhoto) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 92, it) }
            copy.recycle()
        }
    }

    private suspend fun write(name: String, fill: suspend (JpegPdf) -> Unit): File = withContext(Dispatchers.IO) {
        Outbox.newFile(context, "$name.pdf").also { file -> file.outputStream().buffered().use { out -> JpegPdf(out).use { fill(it) } } }
    }

    private suspend fun add(pdf: JpegPdf, id: Long) {
        coroutineContext.ensureActive()
        val row = dao.findById(id) ?: return
        val picture = store.picture(row.uri, if (row.height > row.width * LONG) LONG_PIXELS else PIXELS)
        try {
            if (picture.height <= picture.width * LONG) return pdf.page(picture.jpeg(), picture.width, picture.height)
            val part = (picture.width * PAGE_SHAPE).toInt()
            for (top in 0 until picture.height step part) {
                val slice = Bitmap.createBitmap(picture, 0, top, picture.width, minOf(part, picture.height - top))
                pdf.page(slice.jpeg(), slice.width, slice.height)
                slice.recycle()
            }
        } finally {
            picture.recycle()
        }
    }

    private fun Bitmap.jpeg(): ByteArray = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()

    private fun drawPage(table: ReportTable, rows: List<List<String>>, index: Int): Bitmap {
        val page = Bitmap.createBitmap((JpegPdf.WIDTH * DENSITY).toInt(), (JpegPdf.HEIGHT * DENSITY).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(page)
        canvas.drawColor(Color.WHITE)
        canvas.scale(DENSITY, DENSITY)
        fun paint(size: Float, bold: Boolean = false, ink: Int = Color.BLACK) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            color = ink
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        val left = 40f
        val width = JpegPdf.WIDTH - 2 * left
        var y = 60f
        if (index == 0) {
            canvas.drawText(table.title, left, y, paint(20f, bold = true))
            y += 18f
            canvas.drawText(table.subtitle, left, y, paint(11f, ink = Color.DKGRAY))
            y += 12f
            table.totals.forEach { total ->
                y += 16f
                canvas.drawText(total, left, y, paint(13f, bold = true))
            }
            y += 26f
        }
        val shares = floatArrayOf(0.15f, 0.33f, 0.20f, 0.15f, 0.17f)
        fun draw(cells: List<String>, paint: TextPaint) {
            var x = left
            cells.forEachIndexed { column, cell ->
                val room = width * shares[column] - 6
                val text = TextUtils.ellipsize(cell, paint, room, TextUtils.TruncateAt.END).toString()
                canvas.drawText(text, if (column >= AMOUNTS) x + room - paint.measureText(text) else x, y, paint)
                x += width * shares[column]
            }
        }
        draw(table.header, paint(9f, bold = true, ink = Color.DKGRAY))
        val line = Paint().apply { color = Color.LTGRAY; strokeWidth = 0.6f }
        rows.forEach { cells ->
            y += 7f
            canvas.drawLine(left, y, left + width, y, line)
            y += 14f
            draw(cells, paint(10f))
        }
        canvas.drawText("${index + 1}", JpegPdf.WIDTH / 2, JpegPdf.HEIGHT - 28f, paint(9f, ink = Color.DKGRAY))
        return page
    }

    companion object {
        /** More at once would take minutes and a file no one can send. */
        const val MOST_IMAGES = 60
        private const val ROWS = 28
        private const val AMOUNTS = 3

        /** 200 dots per inch. */
        private const val DENSITY = 200f / 72f
        private const val PIXELS = 3_000_000L
        private const val LONG_PIXELS = 12_000_000L

        /** Higher than this, measured by its width, an image is cut into pages. */
        private const val LONG = 3f
        private const val PAGE_SHAPE = (JpegPdf.HEIGHT - 2 * JpegPdf.MARGIN) / (JpegPdf.WIDTH - 2 * JpegPdf.MARGIN)

        private val placeTags = listOf(
            ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_AREA_INFORMATION, ExifInterface.TAG_GPS_DEST_LATITUDE,
            ExifInterface.TAG_GPS_DEST_LONGITUDE, ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_SPEED,
        )
    }
}
