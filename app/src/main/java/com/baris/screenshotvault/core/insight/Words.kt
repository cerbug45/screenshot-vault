package com.baris.screenshotvault.core.insight

import com.baris.screenshotvault.core.text.SearchText

/**
 * Words and short phrases to look for in recognised text. They are compared in the spelling [SearchText.normalize]
 * leaves, so case, accents and the Turkish i do not matter, and only as whole words.
 */
internal class Words(phrases: String) {
    private val list = phrases.split(',').map { SearchText.tokenize(it) }.filter { it.isNotEmpty() }.distinct()

    fun isIn(tokens: List<String>): Boolean = count(tokens) > 0

    /** How many different phrases are there. */
    fun count(tokens: List<String>): Int = list.count { phrase -> at(tokens, phrase) >= 0 }

    /** Index just after the first phrase found, or -1. */
    fun endIn(tokens: List<String>): Int = list.map { phrase -> at(tokens, phrase).let { if (it < 0) it else it + phrase.size } }
        .filter { it > 0 }.minOrNull() ?: -1

    private fun at(tokens: List<String>, phrase: List<String>): Int = (0..tokens.size - phrase.size).firstOrNull { start ->
        phrase.indices.all { tokens[start + it] == phrase[it] }
    } ?: -1
}
