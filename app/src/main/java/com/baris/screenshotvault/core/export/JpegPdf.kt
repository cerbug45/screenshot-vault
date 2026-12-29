package com.baris.screenshotvault.core.export

import java.io.Closeable
import java.io.OutputStream
import java.util.Locale

/**
 * Writes a PDF whose pages are JPEG pictures. Android's own PdfDocument keeps every picture in memory until the end, which
 * a stack of receipts does not fit into; here each one goes straight to [out].
 */
class JpegPdf(private val out: OutputStream) : Closeable {
    private var position = 0L

    /** Where each object begins, by its number less one. */
    private val offsets = mutableListOf(0L, 0L)
    private val pages = mutableListOf<Int>()

    init {
        // The second line tells programs that move files that this is not text.
        write("%PDF-1.4\n%")
        write(byteArrayOf(0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte()))
        write("\n")
    }

    /** One A4 page with [jpeg] as large as fits inside [margin], in points, at the top of the page. */
    fun page(jpeg: ByteArray, width: Int, height: Int, margin: Float = MARGIN) {
        val scale = minOf((WIDTH - 2 * margin) / width, (HEIGHT - 2 * margin) / height)
        val shownWidth = width * scale
        val shownHeight = height * scale
        val image = begin()
        write("<</Type/XObject/Subtype/Image/Width $width/Height $height/ColorSpace/DeviceRGB/BitsPerComponent 8/Filter/DCTDecode/Length ${jpeg.size}>>\nstream\n")
        write(jpeg)
        write("\nendstream\nendobj\n")
        val drawing = "q %.3f 0 0 %.3f %.3f %.3f cm /I Do Q".format(Locale.ROOT, shownWidth, shownHeight, (WIDTH - shownWidth) / 2, HEIGHT - margin - shownHeight)
        val content = begin()
        write("<</Length ${drawing.length}>>\nstream\n$drawing\nendstream\nendobj\n")
        pages += begin()
        write("<</Type/Page/Parent 2 0 R/MediaBox[0 0 ${WIDTH.toInt()} ${HEIGHT.toInt()}]/Resources<</XObject<</I $image 0 R>>>>/Contents $content 0 R>>\nendobj\n")
    }

    /** Writes the table of contents. Does not close [out]. */
    override fun close() {
        begin(1)
        write("<</Type/Catalog/Pages 2 0 R>>\nendobj\n")
        begin(2)
        write("<</Type/Pages/Count ${pages.size}/Kids[${pages.joinToString(" ") { "$it 0 R" }}]>>\nendobj\n")
        val table = position
        write("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { write("%010d 00000 n \n".format(Locale.ROOT, it)) }
        write("trailer\n<</Size ${offsets.size + 1}/Root 1 0 R>>\nstartxref\n$table\n%%EOF\n")
        out.flush()
    }

    private fun begin(number: Int = offsets.size + 1): Int {
        if (number > offsets.size) offsets += position else offsets[number - 1] = position
        write("$number 0 obj\n")
        return number
    }

    private fun write(text: String) = write(text.toByteArray(Charsets.ISO_8859_1))

    private fun write(bytes: ByteArray) {
        out.write(bytes)
        position += bytes.size
    }

    companion object {
        /** A4 in points. */
        const val WIDTH = 595f
        const val HEIGHT = 842f
        const val MARGIN = 28f
    }
}
