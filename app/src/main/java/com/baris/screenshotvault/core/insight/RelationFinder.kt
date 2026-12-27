package com.baris.screenshotvault.core.insight

import com.baris.screenshotvault.core.database.RelationInput
import com.baris.screenshotvault.core.text.SearchText
import java.time.Instant
import java.time.ZoneId

/** How two images belong together. Stored by name: never rename. */
enum class RelationKind { DOCUMENT, PRODUCT, TRIP, EVENT, PERSON, TOPIC }

data class FoundRelation(val first: Long, val second: Long, val kind: RelationKind, val score: Float)

/** Puts days that are close together into groups, for trips. */
object DayGroups {
    /** Nights at home between two bookings that still make one trip. */
    const val GAP = 3

    /** [spans] are first and last days. Returns the indices of each group, in order of time. */
    fun of(spans: List<Pair<Long, Long>>, gap: Int = GAP): List<List<Int>> {
        val groups = mutableListOf<MutableList<Int>>()
        var end = Long.MIN_VALUE
        spans.indices.sortedBy { spans[it].first }.forEach { index ->
            val (from, to) = spans[index]
            if (groups.isEmpty() || from - end > gap) groups += mutableListOf<Int>()
            groups.last() += index
            end = maxOf(if (groups.last().size == 1) from else end, from, to)
        }
        return groups
    }
}

/**
 * Finds images that belong together by what is written in them: the same booking or invoice number, a payment and its
 * invoice, the papers of one purchase, the documents of one trip, photos from the day of an event, the same phone
 * number, e-mail address or IBAN, or several rare words in common. Faces are not compared.
 */
object RelationFinder {
    const val VERSION = 1

    /** Relations kept for one image, the strongest first. */
    private const val MOST = 20

    /** A word in more images than this says nothing about any two of them. */
    private const val COMMON = 4
    private const val COMMON_CONTACT = 12
    private const val PHOTOS_OF_EVENT = 30
    private const val DAYS_TO_PAY = 45L

    private val purchase = setOf(DocumentType.RECEIPT, DocumentType.INVOICE, DocumentType.ORDER, DocumentType.WARRANTY)
    private val email = Regex("""[\p{L}\d._%+-]+@[\p{L}\d-]+(?:\.[\p{L}\d-]+)*\.\p{L}{2,}""")
    private val phone = Regex("""(?<![\d.,])\+?\(?\d[\d ()\-]{8,16}\d(?![\d.,])""")
    private val iban = Regex("""\b[A-Z]{2}\d{2}(?: ?[A-Z\d]{4}){3,7}(?: ?[A-Z\d]{1,3})?\b""")

    /** What is needed of an image. The text itself is let go, so that a large library fits into memory. */
    class Profile(input: RelationInput) {
        val id = input.id
        val type = DocumentType.entries.firstOrNull { it.name == input.type } ?: DocumentType.NONE
        val merchant = input.merchant?.let { SearchText.tokenize(it).firstOrNull() }
        val day = input.day
        val endDay = input.endDay
        val total = input.totalMinor
        val currency = input.currency
        val reference = input.reference?.filter { it.isLetterOrDigit() }?.uppercase()?.takeIf { it.length >= 5 }
        val photoDay = if (input.isPhoto && input.dateModified > 0) {
            Instant.ofEpochMilli(input.dateModified).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        } else null

        /** Hashes are enough: a false match would need several at once. */
        val words: IntArray = SearchText.tokenize(input.text)
            .filter { word -> if (word.all { it.isDigit() }) word.length >= 6 else word.length >= 4 }
            .map { it.hashCode() }.distinct().toIntArray()
        val contacts: Set<String> = buildSet {
            email.findAll(input.text).forEach { add(it.value.lowercase()) }
            iban.findAll(input.text).forEach { add(it.value.filter { char -> char != ' ' }) }
            phone.findAll(input.text).forEach { match ->
                val digits = match.value.filter { it.isDigit() }
                // Without the country or trunk prefix, so that "0532…" and "+90 532…" are the same.
                if (digits.length in 10..14 && iban.findAll(input.text).none { match.range.first in it.range }) add(digits.takeLast(10))
            }
        }
    }

    fun find(images: List<Profile>): List<FoundRelation> {
        val found = HashMap<Long, FoundRelation>()
        fun relate(a: Int, b: Int, kind: RelationKind, score: Float) {
            if (a == b) return
            val key = minOf(a, b).toLong() * images.size + maxOf(a, b)
            val old = found[key]
            if (old == null || score > old.score) {
                found[key] = FoundRelation(minOf(images[a].id, images[b].id), maxOf(images[a].id, images[b].id), kind, score)
            }
        }
        fun <T : Any> shared(key: (Profile) -> Iterable<T>, most: Int, kind: RelationKind, score: Float) {
            val index = HashMap<T, MutableList<Int>>()
            images.forEachIndexed { at, image -> key(image).forEach { index.getOrPut(it) { ArrayList(2) } += at } }
            index.values.filter { it.size in 2..most }.forEach { group ->
                group.forEachIndexed { i, a -> for (j in i + 1 until group.size) relate(a, group[j], kind, score) }
            }
        }
        shared({ listOfNotNull(it.reference) }, COMMON_CONTACT, RelationKind.DOCUMENT, 0.95f)
        shared({ it.contacts }, COMMON_CONTACT, RelationKind.PERSON, 0.75f)
        payments(images, ::relate)
        trips(images, ::relate)
        events(images, ::relate)
        words(images, ::relate)
        return strongest(found.values)
    }

    /** The same amount in an invoice and in a payment soon after it. */
    private fun payments(images: List<Profile>, relate: (Int, Int, RelationKind, Float) -> Unit) {
        val payments = images.indices.filter { images[it].type == DocumentType.PAYMENT && images[it].total != null }.groupBy { images[it].total }
        images.forEachIndexed { at, bill ->
            if (bill.type != DocumentType.INVOICE && bill.type != DocumentType.ORDER) return@forEachIndexed
            payments[bill.total].orEmpty().filter { other ->
                val payment = images[other]
                val near = bill.day != null && payment.day != null && payment.day - bill.day in -2..DAYS_TO_PAY
                near && (bill.currency == payment.currency || bill.currency == null || payment.currency == null)
            }.forEach { relate(at, it, RelationKind.DOCUMENT, 0.9f) }
        }
    }

    private fun trips(images: List<Profile>, relate: (Int, Int, RelationKind, Float) -> Unit) {
        val travel = images.indices.filter { images[it].type.travel && images[it].type != DocumentType.EVENT && images[it].day != null }
        DayGroups.of(travel.map { images[it].day!! to maxOf(images[it].day!!, images[it].endDay ?: 0) }).forEach { group ->
            val all = group.map { travel[it] }.take(COMMON_CONTACT)
            all.forEachIndexed { i, a -> for (j in i + 1 until all.size) relate(a, all[j], RelationKind.TRIP, 0.8f) }
        }
    }

    private fun events(images: List<Profile>, relate: (Int, Int, RelationKind, Float) -> Unit) {
        val photos = images.indices.filter { images[it].photoDay != null }.groupBy { images[it].photoDay }
        images.forEachIndexed { at, image ->
            if (image.type == DocumentType.EVENT) photos[image.day].orEmpty().take(PHOTOS_OF_EVENT).forEach { relate(at, it, RelationKind.EVENT, 0.7f) }
        }
    }

    /** Rare words in common: two are enough for the papers of one purchase, anything else needs more. */
    private fun words(images: List<Profile>, relate: (Int, Int, RelationKind, Float) -> Unit) {
        val index = HashMap<Int, IntArray>()
        images.forEachIndexed { at, image ->
            image.words.forEach { word ->
                val old = index[word]
                if (old == null) index[word] = intArrayOf(at) else if (old.size <= COMMON) index[word] = old + at
            }
        }
        val pairs = index.values.filter { it.size in 2..COMMON }
        var count = 0
        pairs.forEach { count += it.size * (it.size - 1) / 2 }
        val keys = LongArray(count)
        var next = 0
        pairs.forEach { group ->
            for (i in group.indices) for (j in i + 1 until group.size) keys[next++] = group[i].toLong() * images.size + group[j]
        }
        // Sorted, equal pairs stand together and can be counted without a map.
        keys.sort()
        var start = 0
        while (start < count) {
            var end = start
            while (end < count && keys[end] == keys[start]) end++
            val a = (keys[start] / images.size).toInt()
            val b = (keys[start] % images.size).toInt()
            val common = end - start
            val share = common.toFloat() / minOf(images[a].words.size, images[b].words.size)
            if (images[a].type in purchase && images[b].type in purchase && common >= 2) {
                relate(a, b, RelationKind.PRODUCT, 0.7f)
            } else if (common >= 4 && share >= 0.15f) {
                relate(a, b, RelationKind.TOPIC, (0.4f + common * 0.02f).coerceAtMost(0.65f))
            }
            start = end
        }
    }

    private fun strongest(found: Collection<FoundRelation>): List<FoundRelation> {
        val used = HashMap<Long, Int>()
        return found.sortedWith(compareByDescending<FoundRelation> { it.score }.thenBy { it.first }.thenBy { it.second }).filter {
            val a = used[it.first] ?: 0
            val b = used[it.second] ?: 0
            (a < MOST && b < MOST).also { kept ->
                if (kept) {
                    used[it.first] = a + 1
                    used[it.second] = b + 1
                }
            }
        }
    }
}
