package com.baris.screenshotvault.core.text

/** Gives the names the app shows for its categories, subcategories and built-in tags, in the language it runs in. */
fun interface SearchNames {
    fun book(): NameBook

    /** Also knows what the image model can see, in every language, see [com.baris.screenshotvault.core.vision.LabelBook]. */
    fun wideBook(): NameBook = book()
}

/**
 * One name and what it stands for. "Cart or order" is [divisible]: either word means the same subcategory. "People
 * and pets" is not, since who looks for people does not look for pets.
 */
class SearchName(val text: String, val concept: SearchConcept, val divisible: Boolean = true)

/**
 * The names, ready to be compared with a query, so that whatever the app shows can also be searched for. [turkish]
 * says which endings the words can take.
 */
class NameBook(names: List<SearchName>, val turkish: Boolean) {
    /** [forms] lists, for each word of the name, the beginnings that a word of the query can have. */
    internal class Name(val forms: List<List<String>>, val concept: SearchConcept) {
        val size get() = forms.size
    }

    private val endings = if (turkish) SearchText.TURKISH_ENDINGS else OTHER_ENDINGS

    /** Longer names first, so that the most telling one is found. */
    private val entries: List<Name> = names
        .flatMap { name ->
            val parts = if (name.divisible) name.text.split(JOINERS) else emptyList()
            (listOf(name.text) + parts).map { SearchText.tokenize(it) to name.concept }
        }
        .filter { it.first.isNotEmpty() }
        .groupBy({ it.first }, { it.second })
        .map { (words, concepts) ->
            val forms = words.mapIndexed { index, word ->
                if (turkish && words.size > 1 && index == words.lastIndex) listOf(word) + bare(word) else listOf(word)
            }
            Name(forms, merge(concepts))
        }
        .sortedByDescending { it.size }

    private val widening = entries.filter { it.concept.labels.isNotEmpty() || it.concept.documents.isNotEmpty() }

    /** Every word of every name, for finding out what a mistyped one was meant to be. */
    internal val words: Set<String> = entries.flatMap { it.forms.map { forms -> forms.first() } }.toSet()

    private val tags: Map<List<String>, Set<String>> = names
        .groupBy({ SearchText.tokenize(it.text) }, { it.concept.tags })
        .mapValues { (_, keys) -> keys.flatten().toSet() }

    /**
     * The name that [tokens] spell from [index] on, if there is one. What the wide book adds is joined: "receipts" is a
     * category and, but for its ending, a kind of document as well.
     */
    internal fun nameAt(tokens: List<String>, index: Int, severalWords: Boolean): Name? {
        fun fits(name: Name) = (name.size > 1) == severalWords && name.forms.indices.all { at ->
            val token = tokens.getOrNull(index + at) ?: return@all false
            name.forms[at].any { isForm(token, it) }
        }
        val first = entries.firstOrNull(::fits) ?: return null
        val wide = widening.filter { it !== first && it.size == first.size && fits(it) }
        return if (wide.isEmpty()) first else Name(first.forms, merge(listOf(first.concept) + wide.map { SearchConcept(labels = it.concept.labels, documents = it.concept.documents) }))
    }

    /** A very short word has to be exact: "isim" (name) is not "iş" (work) with an ending. */
    private fun isForm(token: String, word: String) = token == word ||
        (word.length >= MIN_WORD && token.startsWith(word) && token.substring(word.length) in endings)

    /** Keys of the built-in tags that are shown under exactly this name. */
    fun tagsNamed(name: String): Set<String> = tags[SearchText.tokenize(name)].orEmpty()

    /** "tarifi" in "yemek tarifi" already has an ending: "yemek tarifleri" means the same. */
    private fun bare(word: String): List<String> = listOfNotNull(
        word.takeIf { it.endsWith("i") || it.endsWith("u") }?.dropLast(1),
        word.takeIf { it.endsWith("si") || it.endsWith("su") }?.dropLast(2),
    ).filter { it.length >= MIN_WORD }

    private fun merge(concepts: List<SearchConcept>) = SearchConcept(
        concepts.flatMap { it.categories }.toSet(),
        concepts.flatMap { it.subcategories }.toSet(),
        concepts.flatMap { it.tags }.toSet(),
        concepts.flatMap { it.labels }.toSet(),
        concepts.flatMap { it.documents }.toSet(),
        incidental = concepts.all { it.incidental },
    )

    companion object {
        private const val MIN_WORD = 3

        /** Plurals of the other languages the app speaks. */
        private val OTHER_ENDINGS = setOf("", "s", "es", "e", "n", "en")

        /** "or" and "and" in those languages, and the signs that stand for them. */
        private val JOINERS =
            Regex("\\s+(?:ve|veya|or|and|oder|und|o|u|y|ou|et|e|atau|dan)\\s+|\\s*[/,&]\\s*", RegexOption.IGNORE_CASE)

        // Last, because making it uses the two above.
        val EMPTY = NameBook(emptyList(), turkish = false)
    }
}
