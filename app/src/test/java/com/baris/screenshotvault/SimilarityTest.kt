package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.StoredRow
import com.baris.screenshotvault.core.vision.GrayImage
import com.baris.screenshotvault.core.vision.Likeness
import com.baris.screenshotvault.core.vision.Pixels
import com.baris.screenshotvault.core.vision.Prints
import com.baris.screenshotvault.core.vision.Similarity
import java.util.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimilarityTest {
    /** Blocks of different brightness on white, like the text and pictures of a page. */
    private fun page(seed: Long, width: Int = 480, height: Int = 960): Pixels {
        val random = Random(seed)
        val pixels = IntArray(width * height) { -1 }
        repeat(70) {
            val x0 = random.nextInt(width * 3 / 4)
            val y0 = random.nextInt(height)
            val w = width / 12 + random.nextInt(width / 3)
            val h = height / 60 + random.nextInt(height / 20)
            val color = 0xFF000000.toInt() or random.nextInt(0xFFFFFF)
            for (y in y0 until minOf(y0 + h, height)) for (x in x0 until minOf(x0 + w, width)) pixels[y * width + x] = color
        }
        return Pixels(width, height, pixels)
    }

    private fun Pixels.crop(left: Int, top: Int, right: Int, bottom: Int) =
        Pixels(right - left, bottom - top, IntArray((right - left) * (bottom - top)) { pixels[(top + it / (right - left)) * width + left + it % (right - left)] })

    private fun Pixels.half() = Pixels(width / 2, height / 2, IntArray(width / 2 * (height / 2)) { at ->
        val x = at % (width / 2) * 2
        val y = at / (width / 2) * 2
        var argb = 0xFF
        for (shift in listOf(16, 8, 0)) {
            argb = argb shl 8 or listOf(y * width + x, y * width + x + 1, (y + 1) * width + x, (y + 1) * width + x + 1).sumOf { pixels[it] shr shift and 255 } / 4
        }
        argb
    })

    private fun Pixels.preview(): Pixels { var small = this; while (minOf(small.width, small.height) >= 144) small = small.half(); return small }

    private fun row(id: Long, image: Pixels, size: Long = 100): StoredRow {
        val print = Prints.of(image.preview())
        return StoredRow(id, "uri$id", print.hash, Prints.writeCrops(print.crops), print.color, print.sharpness, image.width, image.height, size, 1, "REFERENCE", false, false)
    }

    @Test
    fun copiesAreGroupedWithTheBestFirst() {
        val original = page(1)
        val rows = listOf(row(1, original.half()), row(2, original), row(3, page(2)), row(4, page(3)))
        val group = Similarity.groups(rows.map { Similarity.Item(it) }, emptySet()).single()
        assertEquals(listOf(2L, 1L), group.images.map { it.id })
        assertEquals(listOf(Likeness.COPY), group.likeness)
        assertEquals(100L, group.savings)
    }

    @Test
    fun aCropIsAPieceOfItsOwnImageOnly() {
        val original = page(4)
        val crop = original.crop(0, 60, 480, 900)
        val items = listOf(row(1, original), row(2, crop), row(3, page(5))).map { Similarity.Item(it) }
        val candidate = Similarity.cropCandidates(items).first { it.large == 1L && it.small == 2L }
        val small = GrayImage(crop.preview())
        assertTrue(Prints.contains(GrayImage(original.preview()), small, Prints.PARTS[candidate.part]))
        assertFalse(Prints.contains(GrayImage(page(5).preview()), small, Prints.PARTS[candidate.part]))
        assertEquals(listOf(Likeness.CROP), Similarity.groups(items, setOf(1L to 2L)).single().likeness)
    }

    @Test
    fun emptyImagesAreNotCopiesOfEachOther() {
        val blank = Pixels(200, 400, IntArray(80_000) { -1 })
        assertNull(Prints.of(blank).hash)
        assertTrue(Similarity.groups(listOf(row(1, blank), row(2, blank)).map { Similarity.Item(it) }, emptySet()).isEmpty())
    }

    @Test
    fun printsSurviveStorage() {
        val crops = listOf(-1L, 0L, Long.MIN_VALUE, 42L)
        assertArrayEquals(crops.toLongArray(), Prints.readCrops(Prints.writeCrops(crops)))
        assertEquals(0, Prints.readCrops(null).size)
    }
}
