package com.baris.screenshotvault.core.text

import com.baris.screenshotvault.core.database.SearchMeta
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory

/** Something a word of a query can stand for. An image matches with any of these. */
data class SearchConcept(
    val categories: Set<CatalogCategory> = emptySet(),
    val subcategories: Set<Subcategory> = emptySet(),
    val tags: Set<String> = emptySet(),
)

data class ParsedQuery(
    val tokens: List<String>,
    /** All of them have to match. */
    val concepts: List<SearchConcept>,
    val screenshotsOnly: Boolean,
    /** Words that are not understood; they have to be in the image's text. */
    val rest: List<String>,
) {
    val understood: Boolean get() = concepts.isNotEmpty() || screenshotsOnly
}

/** Turkish and English words for what analysis stores. Nothing is guessed: only stored results can match. */
object SmartSearch {
    private val vocabulary: List<Pair<List<String>, SearchConcept>> = listOf(
        listOf("yemek", "food") to SearchConcept(setOf(CatalogCategory.FOOD), tags = setOf("visual_food", "topic_food")),
        listOf("kedi", "cat") to SearchConcept(tags = setOf("visual_cat")),
        listOf("kopek", "kopeg", "dog") to SearchConcept(tags = setOf("visual_dog")),
        listOf("hayvan", "animal", "pet") to SearchConcept(
            subcategories = setOf(Subcategory.PEOPLE_PETS_PET, Subcategory.NATURE_ANIMAL),
            tags = setOf("visual_animal", "visual_cat", "visual_dog", "visual_pet"),
        ),
        listOf("selfie", "ozcekim") to SearchConcept(
            subcategories = setOf(Subcategory.PEOPLE_PETS_SELFIE), tags = setOf("visual_selfie"),
        ),
        listOf("insan", "kisi", "people", "person") to SearchConcept(
            subcategories = setOf(Subcategory.PEOPLE_PETS_PEOPLE, Subcategory.PEOPLE_PETS_SELFIE),
            tags = setOf("visual_person", "visual_selfie"),
        ),
        listOf("manzara", "landscape") to SearchConcept(
            subcategories = setOf(Subcategory.NATURE_LANDSCAPE), tags = setOf("visual_landscape"),
        ),
        listOf("doga", "nature") to SearchConcept(
            setOf(CatalogCategory.NATURE), tags = setOf("visual_landscape", "visual_plant"),
        ),
        listOf("bitki", "cicek", "ciceg", "plant", "flower") to SearchConcept(
            subcategories = setOf(Subcategory.NATURE_PLANT), tags = setOf("visual_plant"),
        ),
        listOf("fatura", "fis", "makbuz", "receipt", "invoice", "bill") to SearchConcept(
            setOf(CatalogCategory.RECEIPTS), tags = setOf("topic_receipts"),
        ),
        listOf("belge", "dokuman", "document") to SearchConcept(
            setOf(CatalogCategory.DOCUMENTS), tags = setOf("visual_document", "topic_documents"),
        ),
        listOf("alisveris", "shopping") to SearchConcept(setOf(CatalogCategory.SHOPPING), tags = setOf("topic_shopping")),
        listOf("sosyal", "social") to SearchConcept(setOf(CatalogCategory.SOCIAL), tags = setOf("topic_social")),
    )

    private val endings = setOf("", "s", "es", "ler", "lar", "leri", "lari", "i", "u", "si", "su", "lerim", "larim")
    private val fillers = listOf("foto", "gorsel", "resim", "resm", "photo", "picture", "image")

    fun parse(query: String): ParsedQuery {
        val tokens = SearchText.tokenize(query)
        // A quoted phrase is meant literally.
        if (query.any { it in "\"“”„«»「」" }) return ParsedQuery(tokens, emptyList(), false, tokens)
        val concepts = mutableListOf<SearchConcept>()
        val rest = mutableListOf<String>()
        var screenshots = false
        var index = 0
        while (index < tokens.size) {
            val token = tokens[index++]
            val next = tokens.getOrNull(index).orEmpty()
            if ((token == "ekran" && next.startsWith("goruntu")) || (token == "screen" && next.startsWith("shot"))) {
                screenshots = true
                index++
                continue
            }
            if (token.startsWith("screenshot")) {
                screenshots = true
                continue
            }
            val concept = vocabulary.firstOrNull { (words, _) ->
                words.any { token.startsWith(it) && token.substring(it.length) in endings }
            }?.second
            when {
                concept != null -> concepts += concept
                fillers.any { token.startsWith(it) } -> Unit
                else -> rest += token
            }
        }
        return ParsedQuery(tokens, concepts, screenshots, rest)
    }

    /**
     * Ids in the order to show them: the user's own tags, then categories the user chose, then analysis results,
     * then plain text matches. [textHits] match the whole query, [restHits] only the words not understood.
     */
    fun rank(query: ParsedQuery, images: List<SearchMeta>, textHits: List<Long>, restHits: List<Long>): List<Long> {
        val textRank = textHits.withIndex().associate { it.value to it.index }
        val rest = restHits.toHashSet()
        return images.mapNotNull { image ->
            val tier = when {
                matchesOwnTags(query, image) -> 0
                matchesConcepts(query, image, rest) -> if (image.categoryIsManual && query.concepts.isNotEmpty()) 1 else 2
                image.id in textRank -> 3
                else -> return@mapNotNull null
            }
            tier to image
        }.sortedWith(
            compareBy<Pair<Int, SearchMeta>> { it.first }
                .thenBy { if (it.first == 3) textRank.getValue(it.second.id) else 0 }
                .thenByDescending { it.second.dateAdded }
                .thenByDescending { it.second.id },
        ).map { it.second.id }
    }

    private fun matchesOwnTags(query: ParsedQuery, image: SearchMeta): Boolean {
        val names = image.tagNames ?: return false
        val words = SearchText.tokenize(names)
        return query.tokens.isNotEmpty() && query.tokens.all { token -> words.any { it.startsWith(token) } }
    }

    private fun matchesConcepts(query: ParsedQuery, image: SearchMeta, restHits: Set<Long>): Boolean {
        if (!query.understood) return false
        if (query.screenshotsOnly && image.contentFormat != ContentFormat.SCREENSHOT) return false
        if (query.rest.isNotEmpty() && image.id !in restHits) return false
        val category = CatalogCategory.fromId(image.categoryId)
        val subcategory = Subcategory.fromId(image.subcategoryId)
        val tags = image.tagKeys?.split(' ').orEmpty()
        return query.concepts.all { concept ->
            category in concept.categories || subcategory in concept.subcategories || tags.any { it in concept.tags }
        }
    }
}
