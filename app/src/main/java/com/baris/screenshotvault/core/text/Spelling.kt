package com.baris.screenshotvault.core.text

import kotlin.math.abs

/** Finds the word that was probably meant by a mistyped one, among words that are really there. */
object Spelling {
    /** How many slips are forgiven; short words are too easily something else. */
    private fun allowed(length: Int) = when {
        length < 4 -> 0
        length < 8 -> 1
        else -> 2
    }

    /** [candidates] with how often each occurs. Null if nothing is close enough, or [word] itself is among them. */
    fun nearest(word: String, candidates: Map<String, Int>): String? {
        val limit = allowed(word.length)
        if (limit == 0 || word in candidates) return null
        return candidates.keys
            .filter { abs(it.length - word.length) <= limit && it.any(Char::isLetter) }
            .map { it to distance(word, it, limit) }
            .filter { it.second <= limit }
            .minWithOrNull(compareBy<Pair<String, Int>> { it.second }.thenByDescending { candidates.getValue(it.first) }.thenBy { it.first })
            ?.first
    }

    /** Edits between two words, counting two swapped letters as one. Stops counting above [limit]. */
    internal fun distance(a: String, b: String, limit: Int): Int {
        var beforeLast = IntArray(b.length + 1)
        var last = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            var best = i
            for (j in 1..b.length) {
                val same = if (a[i - 1] == b[j - 1]) 0 else 1
                var cost = minOf(last[j] + 1, current[j - 1] + 1, last[j - 1] + same)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) cost = minOf(cost, beforeLast[j - 2] + 1)
                current[j] = cost
                best = minOf(best, cost)
            }
            if (best > limit) return limit + 1
            beforeLast = last
            last = current
        }
        return last[b.length]
    }
}
