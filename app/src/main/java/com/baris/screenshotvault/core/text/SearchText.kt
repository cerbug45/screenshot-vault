package com.baris.screenshotvault.core.text

import java.lang.Character.UnicodeScript
import java.text.Normalizer

/**
 * Turns recognised text and search input into comparable tokens. The index and the query go through the same steps;
 * the stored original text is never changed.
 *
 * - Case is ignored. All four Turkish i letters (I, İ, ı, i) are treated as one, so "ışık", "IŞIK" and "isik" meet.
 * - Accents are ignored for Latin and Greek letters (ş = s, é = e), harakat and hamza for Arabic, ё = е for Cyrillic.
 *   Marks that change the letter in other scripts (й, が, Devanagari vowel signs) are kept.
 * - Chinese and Japanese are written without spaces, so every Han or kana character is its own token and a query
 *   matches any run of adjacent characters.
 */
object SearchText {
    private const val MAX_QUERY_CHARS = 200
    private const val MAX_TERMS = 16

    /** Turkish endings a noun can take in a query, spelled as [normalize] leaves them. */
    internal val TURKISH_ENDINGS = setOf(
        "", "ler", "lar", "leri", "lari", "lerim", "larim", "lerimi", "larimi", "lerin", "larin",
        "i", "u", "si", "su", "yi", "yu", "im", "um", "m", "imi", "umu", "mi", "mu", "in", "un", "nin", "nun",
        // in, from, and "the one in"
        "de", "da", "te", "ta", "den", "dan", "ten", "tan", "deki", "daki", "teki", "taki", "nde", "nda", "nden", "ndan", "ndeki", "ndaki",
    )

    /** Only plurals are cut off for a text search: "toplum" cut to "topl" would also find "toplam". */
    private val TURKISH_PLURALS =
        TURKISH_ENDINGS.filter { it.startsWith("ler") || it.startsWith("lar") }.sortedByDescending { it.length }
    private const val MIN_STEM = 4

    /** Whose it is and where: "ayakkabının" and "ayakkabıda" mean the "ayakkabı" in a receipt. Short words are left alone. */
    private val TURKISH_CASES =
        listOf("ndaki", "ndeki", "daki", "deki", "taki", "teki", "ndan", "nden", "nin", "nun", "dan", "den", "tan", "ten", "nda", "nde", "da", "de", "ta", "te")
    private const val MIN_CASE_STEM = 5

    fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(Normalizer.normalize(text, Normalizer.Form.NFKC), Normalizer.Form.NFD)
        val out = StringBuilder(decomposed.length)
        var base = 0
        var index = 0
        while (index < decomposed.length) {
            val code = decomposed.codePointAt(index)
            index += Character.charCount(code)
            if (Character.getType(code) == Character.NON_SPACING_MARK.toInt()) {
                if (!isIgnorableMark(code, base)) out.appendCodePoint(code)
                continue
            }
            base = code
            when (code) {
                0x0640 -> Unit // Arabic tatweel only stretches a word.
                0x0131 -> out.append('i')
                0x00DF, 0x1E9E -> out.append("ss")
                0x0649 -> out.appendCodePoint(0x064A) // Alef maksura and yeh are used interchangeably.
                0x03C2 -> out.appendCodePoint(0x03C3) // Greek final sigma.
                else -> out.appendCodePoint(Character.toLowerCase(code))
            }
        }
        return Normalizer.normalize(out, Normalizer.Form.NFC)
    }

    private fun isIgnorableMark(mark: Int, base: Int): Boolean = when (UnicodeScript.of(base)) {
        UnicodeScript.LATIN, UnicodeScript.GREEK, UnicodeScript.ARABIC -> true
        UnicodeScript.CYRILLIC -> mark == 0x0308 && (base == 'е'.code || base == 'Е'.code)
        else -> false
    }

    fun tokenize(text: String): List<String> {
        val normalized = normalize(text)
        val tokens = mutableListOf<String>()
        val word = StringBuilder()
        fun flush() {
            if (word.isNotEmpty()) tokens += word.toString()
            word.clear()
        }
        var index = 0
        while (index < normalized.length) {
            val code = normalized.codePointAt(index)
            index += Character.charCount(code)
            when {
                isUnspaced(code) -> {
                    flush()
                    tokens += String(Character.toChars(code))
                }
                Character.isLetterOrDigit(code) || isMark(code) -> word.appendCodePoint(code)
                // Joiners and soft hyphens sit inside words.
                Character.getType(code) == Character.FORMAT.toInt() -> Unit
                else -> flush()
            }
        }
        flush()
        return tokens
    }

    private fun isMark(code: Int): Boolean {
        val type = Character.getType(code)
        return type == Character.NON_SPACING_MARK.toInt() || type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt()
    }

    private fun isUnspaced(code: Int): Boolean {
        if (code == 0x30FC || code == 0x3005) return true // Japanese long vowel and repetition marks.
        return when (UnicodeScript.of(code)) {
            UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA -> Character.isLetter(code)
            else -> false
        }
    }

    /** The first line of [text] in which one of [words] begins a word, cut to a readable length; null if there is none. */
    fun snippet(text: String, words: List<String>): String? {
        if (words.isEmpty()) return null
        val line = text.lineSequence().firstOrNull { line -> tokenize(line).any { token -> words.any { token.startsWith(it) } } } ?: return null
        return line.trim().let { if (it.length <= SNIPPET) it else it.take(SNIPPET).trimEnd() + "…" }
    }

    private const val SNIPPET = 90

    /** The text stored in the full-text index. */
    fun indexBody(text: String): String = tokenize(text).joinToString(" ")

    /**
     * The FTS5 MATCH expression for what the user typed, or null if there is nothing to search for. Every term is
     * required. Quoted text is an exact phrase; other words also match as prefixes. Tokens contain only letters,
     * digits and marks, and each term is quoted, so input can never be read as FTS5 syntax.
     *
     * With [turkish], a word may also stand in the text in another form: "faturalar" finds "fatura" and "kitap"
     * finds "kitabı".
     */
    fun matchQuery(input: String, turkish: Boolean = false): String? {
        val cleaned = input.take(MAX_QUERY_CHARS).replace(Regex("[“”„«»「」]"), "\"")
        val terms = Regex("\"([^\"]*)\"|([^\\s\"]+)").findAll(cleaned).mapNotNull { match ->
            val quoted = match.groups[1] != null
            val tokens = tokenize(match.groups[1]?.value ?: match.groups[2]!!.value)
            if (tokens.isEmpty()) return@mapNotNull null
            val phrase = tokens.joinToString(" ", prefix = "\"", postfix = "\"")
            when {
                quoted || isUnspaced(tokens.last().codePointAt(0)) -> phrase
                turkish && tokens.size == 1 -> {
                    val forms = turkishForms(tokens[0]).map { "\"$it\"*" }
                    if (forms.size == 1) forms[0] else forms.joinToString(" OR ", "(", ")")
                }
                else -> "$phrase*"
            }
        }.take(MAX_TERMS).toList()
        return terms.takeIf { it.isNotEmpty() }?.joinToString(" AND ")
    }

    /** [token], without its plural ending if it has one, and both as they are written before a vowel (kitap, kitab-). */
    private fun turkishForms(token: String): List<String> {
        val stem = TURKISH_PLURALS.firstOrNull { token.endsWith(it) && token.length - it.length >= MIN_STEM }
            ?.let { token.removeSuffix(it) }
        val bare = TURKISH_CASES.firstOrNull { token.endsWith(it) && token.length - it.length >= MIN_CASE_STEM }?.let { token.removeSuffix(it) }
        val forms = listOfNotNull(token, stem, bare).distinct()
        val softened = forms.filter { it.length >= MIN_STEM }.mapNotNull { form ->
            val last = when (form.last()) {
                'p' -> 'b'
                't' -> 'd'
                'k' -> 'g'
                else -> null
            }
            last?.let { form.dropLast(1) + it }
        }
        return (forms + softened).distinct()
    }
}
