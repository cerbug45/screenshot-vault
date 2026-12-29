package com.baris.screenshotvault.core.vision

/** A part of a picture, in its pixels. */
data class Area(val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * Finds what looks like a line of text where no text was read. A model says nothing at all about letters it does not know,
 * so a chat in Korean under an English title would pass for fully read. The search is coarse and fast: it looks for bands
 * of upright strokes, much wider than high, with quiet rows above and below. A photo has strokes too, but no quiet rows.
 */
object UnreadText {
    /** The width a picture is brought to before it is looked at. Letters are about 15 pixels high then. */
    const val WIDTH = 360

    private const val STATUS_BAR = 26
    private const val SEVERAL = 3
    private const val LONG = 54
    private const val CELL = 6
    private const val EDGE = 40
    private const val STROKES = 2
    private const val GAP = 2
    private const val MIN_CELLS = 5
    private const val MIN_HEIGHT = 5
    private const val MAX_HEIGHT = 44
    private const val SHAPE = 2.2f

    /** How much of the height the strokes in one cell of a line add up to. A switch or an arrow has next to none in its middle. */
    private const val STROKE_SHARE = 0.35f
    private const val QUIET = 0.12f
    private const val FULL = 0.55f

    /**
     * [gray] are the brightnesses of the pixels, row by row, and [read] the lines that were recognised. One short band can
     * be a pair of icons, so it takes a longer one or several.
     */
    fun isThere(gray: IntArray, width: Int, height: Int, read: List<Area>): Boolean = left(gray, width, height, read).isNotEmpty()

    /** The bands themselves, the longest first. Empty if there are too few to mean anything. */
    fun left(gray: IntArray, width: Int, height: Int, read: List<Area>): List<Area> {
        // The signs next to the clock of the phone are never read and mean nothing.
        val bands = find(gray, width, height, read).filter { it.top >= STATUS_BAR }
        val counts = bands.size >= SEVERAL || bands.any { it.right - it.left >= LONG }
        return if (counts) bands.sortedByDescending { it.right - it.left } else emptyList()
    }

    internal fun find(gray: IntArray, width: Int, height: Int, read: List<Area>): List<Area> {
        val edges = BooleanArray(gray.size)
        for (y in 0 until height) {
            for (x in 0 until width - 1) {
                val at = y * width + x
                val step = gray[at + 1] - gray[at]
                edges[at] = step > EDGE || step < -EDGE
            }
        }
        // Around what was read: the dots and tails of letters reach over the box of their line.
        read.forEach { area ->
            val room = maxOf(3, (area.bottom - area.top) / 4)
            for (y in maxOf(0, area.top - room) until minOf(height, area.bottom + room)) {
                for (x in maxOf(0, area.left - room) until minOf(width, area.right + room)) edges[y * width + x] = false
            }
        }
        dropFrames(edges, width, height)
        val columns = width / CELL
        val rows = height / CELL
        val busy = BooleanArray(columns * rows) { cell ->
            var strokes = 0
            val left = cell % columns * CELL
            val top = cell / columns * CELL
            for (y in top until top + CELL) for (x in left until left + CELL) if (edges[y * width + x]) strokes++
            strokes >= STROKES
        }
        val seen = BooleanArray(busy.size)
        val found = mutableListOf<Area>()
        for (start in busy.indices) {
            if (!busy[start] || seen[start]) continue
            // Everything that belongs together, with the spaces between letters and words but none between lines.
            var left = columns
            var right = 0
            var top = rows
            var bottom = 0
            val waiting = ArrayDeque(listOf(start))
            seen[start] = true
            while (waiting.isNotEmpty()) {
                val cell = waiting.removeLast()
                val x = cell % columns
                val y = cell / columns
                left = minOf(left, x); right = maxOf(right, x); top = minOf(top, y); bottom = maxOf(bottom, y)
                for (ny in maxOf(0, y - 1)..minOf(rows - 1, y + 1)) {
                    for (nx in maxOf(0, x - 1 - GAP)..minOf(columns - 1, x + 1 + GAP)) {
                        val next = ny * columns + nx
                        if (busy[next] && !seen[next]) { seen[next] = true; waiting += next }
                    }
                }
            }
            if (right - left + 1 >= MIN_CELLS) {
                found += lines(edges, width, Area(left * CELL, top * CELL, (right + 1) * CELL, (bottom + 1) * CELL))
            }
        }
        return found
    }

    /** The sides of a card or a picture are straight for longer than any letter, and would tie everything inside together. */
    private fun dropFrames(edges: BooleanArray, width: Int, height: Int) {
        for (x in 0 until width) {
            var from = 0
            for (y in 0..height) {
                if (y < height && edges[y * width + x]) continue
                if (y - from > MAX_HEIGHT) for (row in from until y) edges[row * width + x] = false
                from = y + 1
            }
        }
    }

    /** Cuts [area] at its quiet rows and keeps the bands that have the shape of a line. */
    private fun lines(edges: BooleanArray, width: Int, area: Area): List<Area> {
        val strokes = IntArray(area.bottom - area.top) { row ->
            val from = (area.top + row) * width
            (area.left until area.right).count { edges[from + it] }
        }
        val limit = maxOf(1f, strokes.max() * QUIET)
        val bands = mutableListOf<Area>()
        var from = -1
        for (row in 0..strokes.size) {
            val isQuiet = row == strokes.size || strokes[row] <= limit
            if (!isQuiet && from < 0) from = row
            if (!isQuiet || from < 0) continue
            band(edges, width, area.copy(top = area.top + from, bottom = area.top + row))?.let(bands::add)
            from = -1
        }
        return bands
    }

    private fun band(edges: BooleanArray, width: Int, area: Area): Area? {
        val height = area.bottom - area.top
        if (height !in MIN_HEIGHT..MAX_HEIGHT) return null
        // Letters follow each other closely. The marks at both ends of a wide but empty row do not make a line.
        val least = maxOf(2f, height * STROKE_SHARE)
        val filled = (area.left until area.right step CELL).map { x ->
            (area.top until area.bottom).sumOf { y -> (x until minOf(x + CELL, area.right)).count { edges[y * width + it] } } >= least
        }
        val first = filled.indexOf(true)
        val last = filled.lastIndexOf(true)
        if (first < 0) return null
        val count = last - first + 1
        if (count < MIN_CELLS || count * CELL < height * SHAPE) return null
        if (filled.count { it } < count * FULL) return null
        return Area(area.left + first * CELL, area.top, area.left + (last + 1) * CELL, area.bottom)
    }
}
