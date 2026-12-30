package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.core.text.StatusBar
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.domain.model.TagKind

/** A tag found by analysis. [key] is stored in the database and backups: never rename it. */
data class AutoTag(val key: String, val kind: TagKind, val confidence: Float)

/** A null [category] means the text does not say clearly enough. [CatalogCategory.OTHER] is never returned. */
data class TextClassification(
    val category: CatalogCategory?,
    val subcategory: Subcategory?,
    /** A score ratio from 0 to 1, not a calibrated probability. Null without a category. */
    val confidence: Float?,
    val tags: List<AutoTag>,
)

/**
 * Deterministic scoring of recognised text by its words ([CategoryRules]) and its form ([TextSigns]). Each term counts
 * once, however often it appears. A category needs [MIN_SCORE] points, which always takes at least two different pieces of
 * evidence, and a lead of [MIN_MARGIN] over the next one; anything closer is left without a
 * category. Text and terms are normalised like the search index (case, Turkish i, accents).
 */
object CategoryClassifier {
    /** Raise this whenever results can change, so that stored screenshots are analysed again. */
    const val VERSION = 4
    const val MIN_SCORE = 5
    const val MIN_MARGIN = 2
    private const val MAX_CHARS = 20_000

    /** Weak words add up in any long text, so there is a limit to what they can do together. */
    private const val MOST_WEAK = 3

    /** What the name of the file says about the app it shows weighs more than any single word. */
    private const val APP_POINTS = 5

    private val attributes = listOf(
        "has_link" to Regex("""https?://|\bwww\.""", RegexOption.IGNORE_CASE),
        "has_email" to Regex("""[\w.+-]+@[\w-]+\.[A-Za-z]{2,}"""),
        "has_iban" to Regex("""\b[A-Z]{2}\d{2}(?: ?\d{4}){3,7}(?: ?\d{1,3})?\b"""),
        "has_phone" to Regex("""(?<!\d)(?:\+90[ -]?|0)5\d{2}[ -]?\d{3}[ -]?\d{2}[ -]?\d{2}(?!\d)"""),
        "has_amount" to Regex("""[₺$€£] ?\d|\d ?(?:[₺€£]|(?:TL|TRY|USD|EUR)\b)"""),
        "has_date" to Regex("""\b(?:(?:0?[1-9]|[12]\d|3[01])[./-](?:0?[1-9]|1[0-2])[./-](?:19|20)\d\d|(?:19|20)\d\d-\d\d-\d\d)\b"""),
    )

    /** Keys of the tags for what a text contains, whatever it is about. */
    val ATTRIBUTE_TAGS: List<String> get() = attributes.map { it.first }

    /**
     * [app] is what the file's name says about the app that was on screen, see [AppHints]. [inside] is what the pictures in it
     * show, see [PictureSigns].
     */
    fun classify(text: String, app: AppHint? = null, inside: List<Pair<String, Int>> = emptyList()): TextClassification {
        val limited = text.take(MAX_CHARS)
        val found = attributes.filter { it.second.containsMatchIn(limited) }
            .map { AutoTag(it.first, TagKind.ATTRIBUTE, 1f) }
        val lines = StatusBar.removed(limited.lines().map { it.trim() }.filter { it.isNotEmpty() })
        val words = SearchText.tokenize(lines.joinToString("\n"))
        if (words.isEmpty() && app == null) return TextClassification(null, null, null, found)

        val index = Index(words)
        val signs = TextSigns.of(lines)
        // Whoever writes about an order in a chat has not placed one: what is said there counts for half.
        val chat = signs.filter { it.subcategory == Subcategory.SOCIAL_CHAT }.sumOf { it.points } +
            index.score(CHAT, prose = false) + (if (app?.subcategory == Subcategory.SOCIAL_CHAT) APP_POINTS else 0)
        val isChat = chat >= CHATTING
        val prose = !isChat && TextSigns.isProse(lines)
        val pictures = PictureSigns.of(inside)
        val scores = CategoryRules.all.map { rule ->
            val formal = signs.filter { it.category == rule.category }.sumOf { it.points }
            val named = if (app?.category == rule.category) APP_POINTS else 0
            val said = index.score(rule.all, prose) + formal + named
            // A picture only counts next to words that point the same way.
            val sum = if (said > 0) said + pictures.filter { it.category == rule.category }.sumOf { it.points } else 0
            rule to if (isChat && rule.category != CatalogCategory.SOCIAL) sum / 2 else sum
        }.sortedByDescending { it.second }
        val (rule, best) = scores[0]
        val second = scores[1].second
        val topics = scores.filter { it.second >= MIN_SCORE }
            .map { AutoTag("topic_${it.first.category.key}", TagKind.TOPIC, ratio(it.second, 0)) }
        val tags = found + topics
        // A feed is full of sentences too. What it looks like speaks for it then, not the words in it.
        val isFormed = signs.filter { it.category == rule.category }.sumOf { it.points } >= MIN_SCORE
        val needed = if (prose && !isFormed) MIN_SCORE + 2 else MIN_SCORE
        if (best < needed || best - second < MIN_MARGIN || (best < CERTAIN && (index.score(CategoryRules.nothing, prose) > 0 || ScreenSigns.isAgenda(lines)))) {
            return TextClassification(null, null, null, tags)
        }

        val subScores = rule.subcategories.map { (subcategory, terms) ->
            val formal = signs.filter { it.subcategory == subcategory }.sumOf { it.points }
            subcategory to index.score(terms, prose) + formal + (if (app?.subcategory == subcategory) APP_POINTS else 0)
        }
        val bestSub = subScores.maxOfOrNull { it.second } ?: 0
        val subcategory = subScores.filter { it.second == bestSub }.singleOrNull()?.first?.takeIf { bestSub >= MIN_SUB_SCORE }
        return TextClassification(rule.category, subcategory, ratio(best, second), tags)
    }

    private const val CHATTING = 5
    private const val MIN_SUB_SCORE = 3

    /** From here on, a text is what it seems even if it also has a code to sign in with in it. */
    private const val CERTAIN = 8
    private val CHAT = CategoryRules.all.first { it.category == CatalogCategory.SOCIAL }.subcategories.getValue(Subcategory.SOCIAL_CHAT)

    private fun ratio(best: Int, second: Int): Float = best.toFloat() / (best + second + 2)

    private class Index(private val words: List<String>) {
        private val positions = HashMap<String, MutableList<Int>>().also { map ->
            words.forEachIndexed { index, word -> map.getOrPut(word) { mutableListOf() }.add(index) }
        }
        private val sorted = positions.keys.sorted()

        fun score(terms: List<Term>, prose: Boolean): Int {
            var points = 0
            var weak = 0
            var isNamed = false
            for (term in terms) {
                if (!matches(term)) continue
                when {
                    term.isName -> isNamed = true
                    term.weight == 1 -> weak++
                    // In running text a word is only a word.
                    prose -> points += term.weight - 1
                    else -> points += term.weight
                }
            }
            return points + (if (prose) 0 else minOf(weak, MOST_WEAK)) + (if (isNamed) 2 else 0)
        }

        private fun matches(term: Term): Boolean {
            if (term.words.size == 1) {
                val word = term.words[0]
                if (!term.prefix) return word in positions
                val at = sorted.binarySearch(word)
                return at >= 0 || sorted.getOrNull(-at - 1)?.startsWith(word) == true
            }
            return positions[term.words[0]].orEmpty().any { start ->
                term.words.indices.all { offset ->
                    val actual = words.getOrNull(start + offset) ?: return@all false
                    val expected = term.words[offset]
                    if (term.prefix && offset == term.words.lastIndex) actual.startsWith(expected) else actual == expected
                }
            }
        }
    }
}
