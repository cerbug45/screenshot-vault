package com.baris.screenshotvault.core.text

import com.baris.screenshotvault.core.database.SearchMeta
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.DocumentWords
import com.baris.screenshotvault.core.insight.Period
import com.baris.screenshotvault.core.insight.PeriodReader
import com.baris.screenshotvault.core.vision.StoredLabels
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Something a word of a query can stand for. An image matches with any of these. */
data class SearchConcept(
    val categories: Set<CatalogCategory> = emptySet(),
    val subcategories: Set<Subcategory> = emptySet(),
    val tags: Set<String> = emptySet(),
    /** Labels of the image model, see [com.baris.screenshotvault.core.vision.LabelBook]. */
    val labels: Set<String> = emptySet(),
    val documents: Set<DocumentType> = emptySet(),
    /** Something many images merely contain, such as a date. It says little about what they are. */
    val incidental: Boolean = false,
)

data class ParsedQuery(
    val tokens: List<String>,
    /** All of them have to match. */
    val concepts: List<SearchConcept>,
    val screenshotsOnly: Boolean,
    /** Words that are not understood; they have to be in the image's text. */
    val rest: List<String>,
    /** Photos are asked for, so screenshots come last. */
    val photos: Boolean = false,
    /** [tokens] without those that only say "picture" or "screenshot". */
    val words: List<String> = tokens,
    /** Quoted, so no other form of a word will do. */
    val literal: Boolean = false,
    /** When it was: the day of the document, or else of the image. */
    val period: Period? = null,
    /** The words that stand for each of [concepts]. */
    val conceptWords: List<List<String>> = emptyList(),
) {
    val understood: Boolean get() = concepts.isNotEmpty() || screenshotsOnly || period != null
}

/** Why an image is among the results. */
sealed interface MatchReason {
    data class OwnTag(val name: String) : MatchReason
    data class Tag(val key: String) : MatchReason
    data class InCategory(val category: CatalogCategory) : MatchReason
    data class InSubcategory(val subcategory: Subcategory) : MatchReason
    data class Document(val type: DocumentType) : MatchReason

    /** [label] is one of the image model's. */
    data class Seen(val label: String) : MatchReason
    data class On(val day: LocalDate) : MatchReason
    data object InText : MatchReason
}

/**
 * One way to understand a query. [restHits] are the images whose text has the words it does not understand. For each
 * concept, [conceptHits] are those that name it in their text: a receipt for shoes says so and shows none.
 */
class Reading(val query: ParsedQuery, restHits: List<Long>, val conceptHits: List<Set<Long>> = emptyList()) {
    val restHits: Set<Long> = restHits.toHashSet()
}

/**
 * Turkish and English words for what analysis stores, and the names the app itself shows. Nothing is guessed: only
 * stored results can match.
 */
object SmartSearch {
    private val vocabulary: List<Pair<List<String>, SearchConcept>> = listOf(
        listOf("yemek", "yemeg", "food") to
            SearchConcept(setOf(CatalogCategory.FOOD), tags = setOf("visual_food", "topic_food")),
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
            setOf(CatalogCategory.RECEIPTS), tags = setOf("topic_receipts", "visual_receipt"),
        ),
        listOf("belge", "dokuman", "document") to SearchConcept(
            setOf(CatalogCategory.DOCUMENTS), tags = setOf("visual_document", "visual_identity", "topic_documents"),
        ),
        listOf("alisveris", "shopping") to SearchConcept(setOf(CatalogCategory.SHOPPING), tags = setOf("topic_shopping")),
        listOf("sosyal", "social") to SearchConcept(setOf(CatalogCategory.SOCIAL), tags = setOf("topic_social")),
    )

    // Each language's endings fit its own words only: "çatı" (roof) is not "cat" + "ı", nor "doğu" (east) "dog" + "u".
    private val english = setOf(
        "food", "cat", "dog", "animal", "pet", "selfie", "people", "person", "landscape", "nature", "plant", "flower",
        "receipt", "invoice", "bill", "document", "shopping", "social",
    )
    private val englishEndings = setOf("", "s", "es")

    /** Looks like "kişi" with an ending, but is "kısım" (part). */
    private const val NOT_A_PERSON = "kisim"

    /** What a screenshot is called, as the beginnings of its words. */
    private val screenshotNames = listOf(
        listOf("screenshot"), listOf("screen", "shot"), listOf("ekran", "goruntu"), listOf("ekran", "resm"),
        listOf("ekran", "resim"), listOf("ekran", "foto"), listOf("ekran", "alinti"), listOf("bildschirmfoto"),
        listOf("captura", "de", "pantalla"), listOf("captura", "de", "tela"), listOf("captura", "de", "ecra"),
        listOf("capture", "d", "ecran"), listOf("tangkapan", "layar"), listOf("cuplikan", "layar"),
    )

    private val fillers = listOf("foto", "gorsel", "resim", "resm", "photo", "picture", "image")

    /** They begin like a filler and still mean something: "resmi belge" is an official document, not any document. */
    private val notFillers = listOf("resmen", "resmiyet", "fotokop", "fotosentez", "fotovolt", "foton", "photosho", "photosy")

    /** Percent. A label less sure than this says too little to answer a search. */
    private const val SURE_LABEL = 65

    private const val OWN_TAG = 0
    private const val CHOSEN_CATEGORY = 1
    private const val ANALYSIS = 2
    private const val TEXT = 3
    private const val WEAK = 4

    /** With [names], the app's own names are understood too. They may be stricter than what is meant without them. */
    fun parse(query: String, names: NameBook = NameBook.EMPTY, today: LocalDate? = null): ParsedQuery {
        val tokens = SearchText.tokenize(query)
        // A quoted phrase is meant literally.
        if (query.any { it in "\"“”„«»「」" }) return ParsedQuery(tokens, emptyList(), false, tokens, literal = true)
        val concepts = mutableListOf<SearchConcept>()
        val rest = mutableListOf<String>()
        val words = mutableListOf<String>()
        val conceptWords = mutableListOf<List<String>>()
        val skipped = mutableListOf<String>()
        var period: Period? = null
        var screenshots = false
        var photos = false
        var index = 0
        while (index < tokens.size) {
            val token = tokens[index]
            val screenshot = screenshotNames.firstOrNull { name ->
                name.indices.all { tokens.getOrNull(index + it)?.startsWith(name[it]) == true }
            }
            if (screenshot != null) {
                screenshots = true
                index += screenshot.size
                continue
            }
            val time = if (today == null || period != null) null else PeriodReader.at(tokens, index, today)
            if (time != null) {
                period = time.period
                index += time.size
                continue
            }
            val longName = names.nameAt(tokens, index, severalWords = true)
            val concept = if (longName == null) conceptOf(token) else null
            val name = longName ?: if (concept == null) names.nameAt(tokens, index, severalWords = false) else null
            val taken = name?.size ?: 1
            when {
                name != null -> concepts += name.concept
                // The wide book adds what the image model and the document rules call the same thing.
                concept != null -> concepts += names.nameAt(tokens, index, severalWords = false)?.concept
                    ?.let { concept.copy(labels = it.labels, documents = it.documents) } ?: concept
                isFiller(token) -> {
                    if (token.startsWith("foto") || token.startsWith("photo")) photos = true
                    index++
                    continue
                }
                today != null && token in DocumentWords.fillers -> {
                    skipped += token
                    index++
                    continue
                }
                else -> rest += token
            }
            words += tokens.subList(index, index + taken)
            if (concepts.size > conceptWords.size) conceptWords += tokens.subList(index, index + taken).toList()
            index += taken
        }
        // "ve" alone is meant as a word after all.
        if (concepts.isEmpty() && !screenshots && period == null) rest += skipped
        return ParsedQuery(tokens, concepts, screenshots, rest, photos, words, period = period, conceptWords = conceptWords)
    }

    private fun conceptOf(token: String): SearchConcept? = vocabulary.firstOrNull { (words, _) ->
        token != NOT_A_PERSON &&
            words.any { word -> hasEnding(token, word, if (word in english) englishEndings else SearchText.TURKISH_ENDINGS) }
    }?.second

    private fun hasEnding(token: String, word: String, endings: Set<String>) =
        token.startsWith(word) && token.substring(word.length) in endings

    private fun isFiller(token: String) =
        token != "resmi" && fillers.any { token.startsWith(it) } && notFillers.none { token.startsWith(it) }

    /**
     * Ids in the order to show them: the user's own tags, then categories the user chose, then analysis results,
     * then plain text matches, then what only a weak sign speaks for. An image takes its best place among the
     * [readings]. [textHits] match the whole query.
     */
    fun rank(readings: List<Reading>, images: List<SearchMeta>, textHits: List<Long>): List<Long> {
        val textRank = textHits.withIndex().associate { it.value to it.index }
        return images.mapNotNull { image ->
            val ownWords = image.tagNames?.let { SearchText.tokenize(it) }.orEmpty()
            val best = readings.mapNotNull { place(it, image, ownWords) }.minOrNull()
            val place = if (image.id in textRank && (best == null || best > TEXT)) TEXT else best
            place?.let { it to image }
        }.sortedWith(
            compareBy<Pair<Int, SearchMeta>> { it.first }
                .thenBy { if (it.first == TEXT) textRank.getValue(it.second.id) else 0 }
                .thenByDescending { it.second.dateAdded }
                .thenByDescending { it.second.id },
        ).map { it.second.id }
    }

    /**
     * Why an image was found, most telling first. [textHit] says that its text has the words; the screen shows where.
     */
    fun explain(readings: List<Reading>, image: SearchMeta, textHit: Boolean): List<MatchReason> {
        val ownWords = image.tagNames?.let { SearchText.tokenize(it) }.orEmpty()
        val query = readings.filter { place(it, image, ownWords) != null }.maxByOrNull { it.query.concepts.size }?.query
        val reasons = mutableListOf<MatchReason>()
        val words = (query ?: readings.first().query).words
        image.tagNames?.lines()?.filter { name ->
            SearchText.tokenize(name).any { own -> words.any { isOwn(it, listOf(own), literal = false) } }
        }?.forEach { reasons += MatchReason.OwnTag(it) }
        if (query != null) {
            val seen = StoredLabels.sure(image.labels, SURE_LABEL)
            val tags = image.tagKeys?.split(' ').orEmpty()
            query.concepts.forEach { concept ->
                val category = CatalogCategory.fromId(image.categoryId)
                val subcategory = Subcategory.fromId(image.subcategoryId)
                val type = concept.documents.firstOrNull { it.name == image.docType }
                val label = seen.firstOrNull { it in concept.labels }
                val tag = tags.firstOrNull { it in concept.tags }
                reasons += when {
                    type != null -> MatchReason.Document(type)
                    subcategory != null && subcategory in concept.subcategories -> MatchReason.InSubcategory(subcategory)
                    category != null && category in concept.categories -> MatchReason.InCategory(category)
                    label != null -> MatchReason.Seen(label)
                    tag != null -> MatchReason.Tag(tag)
                    else -> MatchReason.InText
                }
            }
            if (query.period != null) reasons += MatchReason.On(dayOf(image))
        }
        if (textHit || (query != null && query.rest.isNotEmpty())) reasons += MatchReason.InText
        // Where it stands is the least telling and comes last.
        return reasons.distinct().sortedBy { it == MatchReason.InText }
    }

    /** Null if neither the user's tags nor the analysis answer the query. [ownWords] are those of the user's tags. */
    private fun place(reading: Reading, image: SearchMeta, ownWords: List<String>): Int? {
        val query = reading.query
        fun own(words: List<String>) = words.all { isOwn(it, ownWords, query.literal) }
        if (query.tokens.isNotEmpty() && own(query.tokens)) return OWN_TAG
        if (query.screenshotsOnly && image.contentFormat != ContentFormat.SCREENSHOT) return null
        if (query.words.isNotEmpty() && own(query.words)) return OWN_TAG
        if (!query.understood) return null
        if (query.period != null && dayOf(image) !in query.period) return null
        if (image.id !in reading.restHits) {
            // The shop may be one the user has typed in, which is not in the text.
            val known = ownWords + image.merchant?.let { SearchText.tokenize(it) }.orEmpty()
            if (!query.rest.all { isOwn(it, known, query.literal) }) return null
        }
        val tags = image.tagKeys?.split(' ').orEmpty()
        val seen by lazy(LazyThreadSafetyMode.NONE) { StoredLabels.sure(image.labels, SURE_LABEL) }
        val analysed = query.concepts.withIndex().all { (at, concept) ->
            isFiledUnder(concept, image) || tags.any { it in concept.tags } ||
                (concept.labels.isNotEmpty() && seen.any { it in concept.labels }) ||
                concept.documents.any { it.name == image.docType } || reading.conceptHits.getOrNull(at)?.contains(image.id) == true
        }
        if (!analysed) return null
        val ownKeys = image.ownTagKeys?.split(' ').orEmpty()
        return when {
            query.concepts.isEmpty() -> ANALYSIS
            query.rest.isEmpty() && query.concepts.all { concept -> ownKeys.any { it in concept.tags } } -> OWN_TAG
            query.concepts.all { it.incidental } -> WEAK
            query.photos && !query.screenshotsOnly && image.contentFormat == ContentFormat.SCREENSHOT -> WEAK
            !image.categoryIsManual -> ANALYSIS
            query.concepts.any { isFiledUnder(it, image) } -> CHOSEN_CATEGORY
            // An automatic tag left over from before must not put it first.
            query.concepts.any { isFiledElsewhere(it, image) } -> WEAK
            else -> ANALYSIS
        }
    }

    /** The day an image is about: that of its document if it has one, otherwise when the file was made. */
    fun dayOf(image: SearchMeta): LocalDate = image.docDay?.let { LocalDate.ofEpochDay(it) }
        ?: Instant.ofEpochMilli(if (image.dateModified > 0) image.dateModified else image.dateAdded).atZone(ZoneId.systemDefault()).toLocalDate()

    /** "ked" and "kediler" both mean the user's tag "kedi". */
    private fun isOwn(word: String, ownWords: List<String>, literal: Boolean) = ownWords.any { own ->
        own.startsWith(word) || (!literal && own.length >= 3 &&
            (hasEnding(word, own, SearchText.TURKISH_ENDINGS) || hasEnding(word, own, englishEndings)))
    }

    private fun isFiledUnder(concept: SearchConcept, image: SearchMeta) =
        CatalogCategory.fromId(image.categoryId) in concept.categories ||
            Subcategory.fromId(image.subcategoryId) in concept.subcategories

    /** A cat has no category of its own, so it is not out of place anywhere. */
    private fun isFiledElsewhere(concept: SearchConcept, image: SearchMeta): Boolean {
        val homes = concept.categories + concept.subcategories.map { it.category }
        return homes.isNotEmpty() && CatalogCategory.fromId(image.categoryId) !in homes
    }
}
