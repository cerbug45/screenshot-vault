package com.baris.screenshotvault.data.ocr

import com.baris.screenshotvault.core.insight.WordBox
import java.lang.Character.UnicodeScript

/** The bundled ML Kit models. Each non-Latin model also reads Latin letters. */
enum class OcrScript(val scripts: Set<UnicodeScript>) {
    LATIN(setOf(UnicodeScript.LATIN)),
    CHINESE(setOf(UnicodeScript.HAN)),
    JAPANESE(setOf(UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA)),
    KOREAN(setOf(UnicodeScript.HANGUL)),
    DEVANAGARI(setOf(UnicodeScript.DEVANAGARI)),
}

data class OcrLine(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val confidence: Float,
    val script: OcrScript,
    /** The single words, only filled in where someone asks for them. */
    val words: List<WordBox> = emptyList(),
)

/**
 * Combines what several models saw in the same picture. The Latin result is the base and keeps its reading order.
 * Another model's line is used only if a real share of it is in that model's own script; it then replaces the lines
 * it covers (the Latin model's guess at those characters) or is added if it covers nothing.
 */
object LineMerger {
    private const val MIN_OWN_SCRIPT_SHARE = 0.3f
    private const val MIN_CONFIDENCE = 0.3f
    private const val LATIN_MARGIN = 0.1f

    fun merge(results: Map<OcrScript, List<OcrLine>>): List<OcrLine> {
        val merged = results[OcrScript.LATIN].orEmpty().toMutableList()
        for (script in OcrScript.entries - OcrScript.LATIN) {
            for (line in results[script].orEmpty()) {
                if (line.confidence < MIN_CONFIDENCE || ownScriptShare(line) < MIN_OWN_SCRIPT_SHARE) continue
                val covered = merged.indices.filter { overlaps(merged[it], line) }
                if (covered.isEmpty()) {
                    merged += line
                } else if (covered.all { beats(line, merged[it]) }) {
                    val position = covered.first()
                    covered.asReversed().forEach { merged.removeAt(it) }
                    merged.add(position, line)
                }
            }
        }
        return merged
    }

    private fun beats(candidate: OcrLine, current: OcrLine): Boolean = when {
        current.script == OcrScript.LATIN -> candidate.confidence >= current.confidence - LATIN_MARGIN
        // Kana means Japanese, which the Chinese model cannot read.
        current.script == OcrScript.CHINESE && hasKana(candidate.text) && !hasKana(current.text) -> true
        else -> candidate.confidence > current.confidence
    }

    private fun hasKana(text: String) = text.codePoints().anyMatch {
        val script = UnicodeScript.of(it)
        script == UnicodeScript.HIRAGANA || script == UnicodeScript.KATAKANA
    }

    private fun ownScriptShare(line: OcrLine): Float {
        val letters = line.text.codePoints().filter { Character.isLetter(it) }.count()
        return if (letters == 0L) 0f else line.ownLetters().toFloat() / letters
    }

    /** True if the two boxes share more than half of the smaller one. */
    private fun overlaps(a: OcrLine, b: OcrLine): Boolean {
        val width = minOf(a.right, b.right) - maxOf(a.left, b.left)
        val height = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        if (width <= 0 || height <= 0) return false
        fun area(line: OcrLine) = (line.right - line.left).toLong() * (line.bottom - line.top)
        return width.toLong() * height * 2 > minOf(area(a), area(b))
    }
}
