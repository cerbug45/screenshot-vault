package com.baris.screenshotvault.core.vision

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A small version of an image: [pixels] are ARGB, row by row. */
class Pixels(val width: Int, val height: Int, val pixels: IntArray)

/** What is kept of an image for comparing it, see [Prints]. */
data class Print(val hash: Long?, val crops: List<Long>, val color: Long, val sharpness: Float)

/** Brightness of a small image, prepared so that the average of any part of it is one step. */
class GrayImage(image: Pixels) {
    val width = image.width
    val height = image.height

    /** Sums of everything above and to the left. */
    private val sums = LongArray((width + 1) * (height + 1))

    init {
        for (y in 0 until height) {
            var row = 0L
            for (x in 0 until width) {
                row += gray(image.pixels[y * width + x])
                sums[(y + 1) * (width + 1) + x + 1] = sums[y * (width + 1) + x + 1] + row
            }
        }
    }

    /** The edges are parts of the whole, from 0 to 1. */
    fun mean(left: Double, top: Double, right: Double, bottom: Double): Double {
        val x0 = (left * width).roundToInt().coerceIn(0, width - 1)
        val y0 = (top * height).roundToInt().coerceIn(0, height - 1)
        val x1 = (right * width).roundToInt().coerceIn(x0 + 1, width)
        val y1 = (bottom * height).roundToInt().coerceIn(y0 + 1, height)
        val stride = width + 1
        val sum = sums[y1 * stride + x1] - sums[y0 * stride + x1] - sums[y1 * stride + x0] + sums[y0 * stride + x0]
        return sum.toDouble() / ((x1 - x0) * (y1 - y0))
    }

    /** The averages of [columns] by [rows] equal fields inside [part]. */
    fun grid(part: Part, columns: Int, rows: Int): DoubleArray {
        val w = (part.right - part.left) / columns
        val h = (part.bottom - part.top) / rows
        return DoubleArray(columns * rows) { at ->
            val x = at % columns
            val y = at / columns
            mean(part.left + x * w, part.top + y * h, part.left + (x + 1) * w, part.top + (y + 1) * h)
        }
    }

    companion object {
        fun gray(argb: Int): Int = ((argb shr 16 and 255) * 77 + (argb shr 8 and 255) * 150 + (argb and 255) * 29) shr 8
    }
}

/** A rectangle inside an image, in parts of its sides. */
data class Part(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width get() = right - left
    val height get() = bottom - top

    companion object {
        val WHOLE = Part(0.0, 0.0, 1.0, 1.0)
    }
}

/**
 * Turns an image into a few numbers that stay nearly the same when it is resized or compressed again. The numbers say
 * where it gets brighter from one field to the next, so they do not say what the image shows.
 */
object Prints {
    const val VERSION = 1

    /** Differences below this are noise from compression; in even areas they would otherwise decide. */
    private const val NOISE = 1.5

    /** With fewer visible steps an image is close to empty, and every empty image looks like every other. */
    private const val LEAST_STEPS = 9

    /** The parts that are usually left when someone crops an image: without bars, a half, the middle. */
    val PARTS: List<Part> = buildList {
        listOf(0.04, 0.08, 0.12, 0.2, 0.3, 0.4, 0.5).forEach {
            add(Part(0.0, it, 1.0, 1.0))
            add(Part(0.0, 0.0, 1.0, 1 - it))
        }
        listOf(0.04, 0.08, 0.12, 0.16, 0.2, 0.25, 0.3).forEach { add(Part(0.0, it, 1.0, 1 - it)) }
        listOf(0.05, 0.1, 0.15, 0.2, 0.25).forEach { add(Part(it, it, 1 - it, 1 - it)) }
        listOf(0.1, 0.2, 0.3).forEach {
            add(Part(it, 0.0, 1.0, 1.0))
            add(Part(0.0, 0.0, 1 - it, 1.0))
        }
    }

    fun of(image: Pixels): Print {
        val gray = GrayImage(image)
        val across = across(gray, Part.WHOLE)
        val down = down(gray)
        val steps = steps(gray)
        return Print(
            hash = across.takeIf { steps >= LEAST_STEPS },
            // The second half of the whole comes first, then the parts.
            crops = listOf(down) + PARTS.map { across(gray, it) },
            color = color(image),
            sharpness = sharpness(image),
        )
    }

    private fun across(gray: GrayImage, part: Part): Long {
        val grid = gray.grid(part, 9, 8)
        var hash = 0L
        for (y in 0 until 8) for (x in 0 until 8) if (grid[y * 9 + x + 1] - grid[y * 9 + x] > NOISE) hash = hash or (1L shl (y * 8 + x))
        return hash
    }

    private fun down(gray: GrayImage): Long {
        val grid = gray.grid(Part.WHOLE, 8, 9)
        var hash = 0L
        for (y in 0 until 8) for (x in 0 until 8) if (grid[(y + 1) * 8 + x] - grid[y * 8 + x] > NOISE) hash = hash or (1L shl (y * 8 + x))
        return hash
    }

    private fun steps(gray: GrayImage): Int {
        val grid = gray.grid(Part.WHOLE, 9, 8)
        return (0 until 64).count { abs(grid[it / 8 * 9 + it % 8 + 1] - grid[it / 8 * 9 + it % 8]) > NOISE }
    }

    /** Four by four fields with two bits each for how blue and how red they are. */
    private fun color(image: Pixels): Long {
        val sums = Array(16) { LongArray(4) }
        for (y in 0 until image.height) for (x in 0 until image.width) {
            val field = sums[y * 4 / image.height * 4 + x * 4 / image.width]
            val argb = image.pixels[y * image.width + x]
            field[0] += (argb shr 16 and 255).toLong()
            field[1] += (argb shr 8 and 255).toLong()
            field[2] += (argb and 255).toLong()
            field[3]++
        }
        var bits = 0L
        sums.forEachIndexed { at, (r, g, b, count) ->
            if (count == 0L) return@forEachIndexed
            val gray = (r * 77 + g * 150 + b * 29) / 256
            val blue = level((b - gray) / count)
            val red = level((r - gray) / count)
            bits = bits or ((blue * 4 + red).toLong() shl (at * 4))
        }
        return bits
    }

    private fun level(difference: Long) = when {
        difference < -24 -> 0
        difference < 0 -> 1
        difference < 24 -> 2
        else -> 3
    }

    /** How strongly neighbouring pixels differ, at the size of the small version. Blurred images are far lower. */
    private fun sharpness(image: Pixels): Float {
        val w = image.width
        if (w < 3 || image.height < 3) return 0f
        val gray = IntArray(image.pixels.size) { GrayImage.gray(image.pixels[it]) }
        var sum = 0.0
        var squares = 0.0
        var count = 0
        for (y in 1 until image.height - 1) for (x in 1 until w - 1) {
            val at = y * w + x
            val value = (4 * gray[at] - gray[at - 1] - gray[at + 1] - gray[at - w] - gray[at + w]).toDouble()
            sum += value
            squares += value * value
            count++
        }
        val mean = sum / count
        return (squares / count - mean * mean).toFloat()
    }

    fun distance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** From 0 for the same colours up to 96. */
    fun colorDistance(a: Long, b: Long): Int = (0 until 32).sumOf { abs(((a shr (it * 2)) and 3L) - ((b shr (it * 2)) and 3L)).toInt() }

    fun writeCrops(crops: List<Long>): String = crops.joinToString(" ") { java.lang.Long.toHexString(it) }

    fun readCrops(stored: String?): LongArray = stored.orEmpty().split(' ').filter { it.isNotEmpty() }.map { java.lang.Long.parseUnsignedLong(it, 16) }.toLongArray()

    /**
     * Looks closely whether [small] is a piece of [large], starting from [part]. The crop is rarely exactly one of
     * [PARTS], so its edges are moved until they fit best.
     */
    fun contains(large: GrayImage, small: GrayImage, part: Part): Boolean = fit(large, small, part) >= SAME_PICTURE

    /** How well the best fitting piece of [large] is like [small], up to 1. */
    internal fun fit(large: GrayImage, small: GrayImage, part: Part): Double {
        val fine = steps(small.grid(Part.WHOLE, FIELDS, FIELDS), FIELDS)
        // A nearly empty piece would fit into anything.
        if (fine.count { it != 0.0 } < LEAST_EDGES) return 0.0
        var best = part
        var likeness = 0.0
        // Coarse fields first: they show the way from further off, the fine ones tell similar images apart.
        for ((fields, step) in listOf(10 to 0.03, 20 to 0.012, FIELDS to 0.006, FIELDS to 0.002)) {
            val wanted = if (fields == FIELDS) fine else steps(small.grid(Part.WHOLE, fields, fields), fields)
            fun like(part: Part) = likeness(steps(large.grid(part, fields, fields), fields), wanted)
            likeness = like(best)
            var better = true
            var rounds = 0
            while (better && rounds++ < 15) {
                better = false
                for (move in moves) {
                    val next = Part(
                        best.left + move[0] * step, best.top + move[1] * step, best.right + move[2] * step, best.bottom + move[3] * step,
                    )
                    if (next.left < -1e-9 || next.top < -1e-9 || next.right > 1 + 1e-9 || next.bottom > 1 + 1e-9 || next.width < 0.2 || next.height < 0.2) continue
                    val found = like(next)
                    if (found > likeness) {
                        likeness = found
                        best = next
                        better = true
                    }
                }
            }
            if (likeness < HOPELESS) return likeness
        }
        return likeness
    }

    /**
     * From each field to the next one, across and down. Strong edges are cut to a common height: otherwise two screens
     * with the same dark bar would be alike, whatever stands below it.
     */
    private fun steps(grid: DoubleArray, fields: Int): DoubleArray {
        val across = fields * (fields - 1)
        return DoubleArray(across * 2) { at ->
            val step = if (at < across) {
                val cell = at / (fields - 1) * fields + at % (fields - 1)
                grid[cell + 1] - grid[cell]
            } else {
                grid[at - across + fields] - grid[at - across]
            }
            if (abs(step) < NOISE) 0.0 else step.coerceIn(-STRONG, STRONG)
        }
    }

    private const val FIELDS = 40
    private const val STRONG = 8.0
    private const val LEAST_EDGES = 60
    private const val HOPELESS = 0.35
    private const val SAME_PICTURE = 0.6

    /** Moving one edge, or the whole part. */
    private val moves = buildList {
        for (sign in listOf(-1, 1)) {
            for (edge in 0 until 4) add(IntArray(4) { if (it == edge) sign else 0 })
            add(intArrayOf(0, sign, 0, sign))
            add(intArrayOf(sign, 0, sign, 0))
        }
    }

    /** Correlation of the fields; brightness and contrast as a whole do not matter. */
    internal fun likeness(a: DoubleArray, b: DoubleArray): Double {
        val meanA = a.average()
        val meanB = b.average()
        var ab = 0.0
        var aa = 0.0
        var bb = 0.0
        for (i in a.indices) {
            val x = a[i] - meanA
            val y = b[i] - meanB
            ab += x * y
            aa += x * x
            bb += y * y
        }
        return if (aa < 1 || bb < 1) 0.0 else ab / sqrt(aa * bb)
    }
}
