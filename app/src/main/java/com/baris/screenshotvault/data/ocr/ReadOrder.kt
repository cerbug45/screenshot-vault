package com.baris.screenshotvault.data.ocr

import java.lang.Character.UnicodeScript

/** What is left open about a picture after the first models have read it. */
enum class Doubt {
    NONE,

    /** Nothing was read at all. Most pictures without text really have none. */
    EMPTY,

    /** There seems to be text that nobody has read. */
    UNREAD,
}

/**
 * How one image is to be read. Every model searches the whole picture for itself, so each costs as much as the first.
 *
 * All images are read with [first]. The models that have found something in the user's images before, [likely], are asked
 * wherever text seems to be left. [rest] are all others; they are only asked if it is their turn, see [ScriptPlan].
 */
data class ReadOrder(
    val first: Set<OcrScript>,
    val likely: Set<OcrScript> = emptySet(),
    val rest: Set<OcrScript> = emptySet(),
    val tryUnread: Boolean = false,
    val tryEmpty: Boolean = false,
) {
    fun further(doubt: Doubt): Set<OcrScript> = when (doubt) {
        Doubt.NONE -> emptySet()
        Doubt.EMPTY -> if (tryEmpty) likely + rest else emptySet()
        Doubt.UNREAD -> if (tryUnread) likely + rest else likely
    }
}

/**
 * What came of it. [found] are the scripts other than Latin that are in the image without a doubt. [tried] says that the
 * models that are rarely asked have been, [isPostponed] that they should be one day.
 */
data class Reading(
    val text: String,
    val found: Set<OcrScript> = emptySet(),
    val doubt: Doubt = Doubt.NONE,
    val tried: Boolean = false,
    val isPostponed: Boolean = false,
)

/** Which scripts are really in [lines]. Icons are easily taken for single Chinese or Japanese signs, so it takes a few in one line. */
internal fun foundScripts(lines: List<OcrLine>): Set<OcrScript> = lines
    .filter { it.script != OcrScript.LATIN && it.confidence >= SURE }
    .groupBy { it.script }
    .filterValues { of ->
        val rows = of.map { it.ownSigns() }.filter { it.size >= IN_A_ROW }
        rows.sumOf { it.size } >= MIN_LETTERS && rows.flatten().toSet().size >= DIFFERENT
    }.keys

/** A good part of it is what a model makes of letters it does not know. */
internal fun isGuesswork(lines: List<OcrLine>): Boolean {
    val all = lines.sumOf { it.text.length }
    return all > 0 && lines.filter { it.isGuess }.sumOf { it.text.length } >= all * GUESSED_SHARE
}

internal val OcrLine.isGuess: Boolean get() = confidence < GUESS

/** Its letters in the script of the model that has read it. */
private fun OcrLine.ownSigns(): List<Int> =
    text.codePoints().filter { Character.isLetter(it) && UnicodeScript.of(it) in script.scripts }.toArray().toList()

/** How many of its letters are in the script of the model that has read it. */
internal fun OcrLine.ownLetters(): Int = ownSigns().size

private const val SURE = 0.5f
private const val IN_A_ROW = 3
private const val MIN_LETTERS = 4
private const val DIFFERENT = 3
private const val GUESS = 0.5f
private const val GUESSED_SHARE = 0.3f
