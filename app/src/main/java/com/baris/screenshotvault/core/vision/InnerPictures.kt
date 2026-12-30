package com.baris.screenshotvault.core.vision

/**
 * Finds the pictures a screen shows: a dish in a delivery app, a pair of shoes in a shop, a face in a call. Seen as a whole,
 * a screen looks like a screen and nothing else; its pictures on their own tell a good deal about it. A picture has many
 * colours that run into each other, where buttons, cards and text have few with plain areas between them.
 */
object InnerPictures {
    /** The shorter side a screen is brought to before it is looked at. */
    const val SIDE = 360

    /** Pictures are looked at one by one, so there is a limit. The largest say the most. */
    const val MOST = 4
    private const val BLOCK = 12

    /** Smaller ones are icons and round portraits. */
    private const val MIN_BLOCKS = 5
    private const val MIN_COLOURS = 10
    private const val MOST_FLAT = 0.45f
    private const val MIN_FILLED = 0.6f

    /** [pixels] are colours as Android writes them, row by row. The largest picture comes first. */
    fun find(pixels: IntArray, width: Int, height: Int): List<Area> {
        val columns = width / BLOCK
        val rows = height / BLOCK
        val isPicture = BooleanArray(columns * rows) { block -> looksPainted(pixels, width, block % columns * BLOCK, block / columns * BLOCK) }
        val seen = BooleanArray(isPicture.size)
        val found = mutableListOf<Area>()
        for (start in isPicture.indices) {
            if (!isPicture[start] || seen[start]) continue
            var left = columns
            var right = 0
            var top = rows
            var bottom = 0
            var count = 0
            val waiting = ArrayDeque(listOf(start))
            seen[start] = true
            while (waiting.isNotEmpty()) {
                val block = waiting.removeLast()
                val x = block % columns
                val y = block / columns
                count++
                left = minOf(left, x); right = maxOf(right, x + 1); top = minOf(top, y); bottom = maxOf(bottom, y + 1)
                fun visit(next: Int) {
                    if (isPicture[next] && !seen[next]) { seen[next] = true; waiting += next }
                }
                if (x > 0) visit(block - 1)
                if (x < columns - 1) visit(block + 1)
                if (y > 0) visit(block - columns)
                if (y < rows - 1) visit(block + columns)
            }
            val size = (right - left) * (bottom - top)
            if (minOf(right - left, bottom - top) >= MIN_BLOCKS && count >= size * MIN_FILLED) {
                found += Area(left * BLOCK, top * BLOCK, right * BLOCK, bottom * BLOCK)
            }
        }
        return found.sortedByDescending { (it.right - it.left) * (it.bottom - it.top) }.take(MOST)
    }

    private fun looksPainted(pixels: IntArray, width: Int, left: Int, top: Int): Boolean {
        // A set of 4,096 bits: colours to the nearest sixteenth of each part.
        val colours = LongArray(64)
        var different = 0
        var flat = 0
        for (y in top until top + BLOCK) {
            for (x in left until left + BLOCK) {
                val pixel = pixels[y * width + x]
                val red = pixel shr 16 and 255
                val green = pixel shr 8 and 255
                val blue = pixel and 255
                val key = (red shr 4 shl 8) or (green shr 4 shl 4) or (blue shr 4)
                val bit = 1L shl (key and 63)
                if (colours[key shr 6] and bit == 0L) {
                    colours[key shr 6] = colours[key shr 6] or bit
                    different++
                }
                if (x > left) {
                    val before = pixels[y * width + x - 1]
                    if (near(red, before shr 16 and 255) && near(green, before shr 8 and 255) && near(blue, before and 255)) flat++
                }
            }
        }
        return different >= MIN_COLOURS && flat < BLOCK * (BLOCK - 1) * MOST_FLAT
    }

    private fun near(a: Int, b: Int) = a - b in -1..1
}
