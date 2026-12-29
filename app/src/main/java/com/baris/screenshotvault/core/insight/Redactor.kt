package com.baris.screenshotvault.core.insight

/** A word and where it stands in a picture, in its pixels. */
data class WordBox(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * Finds the words of a picture that say something sensitive. Whole words are given back: a number is not readable by its
 * other half, and a mask that is a little too wide does no harm.
 */
object Redactor {
    /** [lines] are the words of each line in reading order. The result holds their numbers, counted through all lines. */
    fun find(lines: List<List<WordBox>>): Map<SensitiveKind, Set<Int>> {
        val text = StringBuilder()
        val ranges = mutableListOf<IntRange>()
        lines.forEach { line ->
            line.forEachIndexed { index, word ->
                if (index > 0) text.append(' ')
                val start = text.length
                // One line stays one line, whatever a model puts into a word.
                text.append(word.text.replace('\n', ' '))
                ranges += start until text.length
            }
            text.append('\n')
        }
        val found = sortedMapOf<SensitiveKind, MutableSet<Int>>()
        SensitiveScanner.places(text.toString()).forEach { place ->
            ranges.forEachIndexed { index, word ->
                if (word.first <= place.range.last && place.range.first <= word.last) found.getOrPut(place.kind) { mutableSetOf() } += index
            }
        }
        return found
    }

    /** The areas that cover the words numbered in [hidden]. Neighbours are covered together, so that no gap tells how long they are. */
    fun masks(lines: List<List<WordBox>>, hidden: Set<Int>): List<WordBox> {
        val areas = mutableListOf<WordBox>()
        var number = 0
        lines.forEach { line ->
            var open: WordBox? = null
            line.forEach { word ->
                if (number++ in hidden) {
                    val room = maxOf(2, (word.bottom - word.top) / 8)
                    val area = WordBox("", word.left - room, word.top - room, word.right + room, word.bottom + room)
                    open = open?.let { WordBox("", minOf(it.left, area.left), minOf(it.top, area.top), maxOf(it.right, area.right), maxOf(it.bottom, area.bottom)) } ?: area
                } else {
                    open?.let(areas::add)
                    open = null
                }
            }
            open?.let(areas::add)
        }
        return areas
    }
}
