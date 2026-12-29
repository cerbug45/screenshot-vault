package com.baris.screenshotvault.core.vision

import kotlin.math.ln
import com.baris.screenshotvault.core.database.StoredRow
import kotlin.math.abs

/** COPY is the same picture in another size or quality, CROP a piece of it, SIMILAR a different picture that looks alike. */
enum class Likeness { COPY, CROP, SIMILAR }

/** [images] has the best one first; [likeness] says how each of the others is related to it. */
data class SimilarGroup(val images: List<StoredRow>, val likeness: List<Likeness>) {
    /** What the others take up. */
    val savings: Long get() = images.drop(1).sumOf { it.fileSize }

    /** Stays the same as long as the same images are in the group. */
    val key: String get() = "similar:" + images.map { it.id }.sorted().joinToString(",")
}

/** Groups images by their prints. The limits were set by comparing copies and crops of photos and screenshots with others. */
object Similarity {
    private const val COPY = 14
    private const val COPY_COLOR = 20
    private const val ALIKE = 24
    private const val ALIKE_COLOR = 8
    private const val CROP = 14
    private const val SAME_SHAPE = 0.04
    private const val CROP_SHAPE = 0.12

    /** A piece of an image that may be [small]. [part] is one of [Prints.PARTS]. */
    data class CropCandidate(val large: Long, val small: Long, val part: Int, val distance: Int)

    class Item(val row: StoredRow) {
        val hash = row.hash
        val crops = Prints.readCrops(row.crops)
        internal val hasPrint = row.hash != null && crops.isNotEmpty()
        internal val across = row.hash ?: 0
        internal val down = if (crops.isEmpty()) 0 else crops[0]
        val color = row.color ?: 0
        val shape = row.width.toDouble() / row.height.coerceAtLeast(1)
        val pixels = row.width.toLong() * row.height

        /** Sharpness in steps of double: smaller differences come from compression and say nothing about quality. */
        val detail = ln((row.sharpness ?: 0f) + 1.0).div(ln(2.0)).toInt()
    }

    private fun distance(a: Item, b: Item): Int {
        if (!a.hasPrint || !b.hasPrint) return Int.MAX_VALUE
        return Prints.distance(a.across, b.across) + Prints.distance(a.down, b.down)
    }

    internal fun likeness(a: Item, b: Item): Likeness? {
        // The cheapest test that rules most pairs out comes first: a large library has millions of pairs.
        val distance = distance(a, b)
        if (distance > ALIKE || abs(a.shape / b.shape - 1) > SAME_SHAPE) return null
        val color = Prints.colorDistance(a.color, b.color)
        return when {
            distance <= COPY && color <= COPY_COLOR -> Likeness.COPY
            color <= ALIKE_COLOR -> Likeness.SIMILAR
            else -> null
        }
    }

    /** Pairs worth a closer look, the most promising of each image first. */
    fun cropCandidates(items: List<Item>, perImage: Int = 6): List<CropCandidate> {
        val shapes = Prints.PARTS.map { it.width / it.height }
        // A library has few shapes, so which parts of one can have another is only worked out once.
        val fitting = HashMap<Pair<Double, Double>, IntArray>()
        fun fitting(large: Item, small: Item) = fitting.getOrPut(large.shape to small.shape) {
            shapes.indices.filter { abs(large.shape * shapes[it] / small.shape - 1) <= CROP_SHAPE }.toIntArray()
        }
        return items.filter { it.hash != null }.flatMap { small ->
            items.mapNotNull { large ->
                // A crop cannot have more pixels than what it was cut from.
                if (large === small || large.pixels <= small.pixels || large.crops.size <= shapes.size) return@mapNotNull null
                var best: CropCandidate? = null
                for (part in fitting(large, small)) {
                    val distance = Prints.distance(large.crops[part + 1], small.hash!!)
                    if (distance <= CROP && distance < (best?.distance ?: Int.MAX_VALUE)) best = CropCandidate(large.row.id, small.row.id, part, distance)
                }
                best
            }.sortedBy { it.distance }.take(perImage)
        }
    }

    /**
     * Every image is in one group at most. Groups form around their best image, so that a chain of small steps does not
     * join two images that have nothing in common. [crops] holds the confirmed ones, the whole image first.
     */
    fun groups(items: List<Item>, crops: Set<Pair<Long, Long>>): List<SimilarGroup> {
        val best = items.sortedWith(
            compareByDescending<Item> { it.pixels }.thenByDescending { it.detail }.thenByDescending { it.row.fileSize }.thenBy { it.row.id },
        )
        val taken = HashSet<Long>()
        val groups = mutableListOf<SimilarGroup>()
        fun gather(wanted: (Item, Item) -> Likeness?) {
            for (center in best) {
                if (center.row.id in taken) continue
                var others: MutableList<Pair<StoredRow, Likeness>>? = null
                for (other in best) {
                    if (other === center) continue
                    val likeness = wanted(center, other) ?: continue
                    if (other.row.id !in taken) (others ?: mutableListOf<Pair<StoredRow, Likeness>>().also { others = it }) += other.row to likeness
                }
                val found = others ?: continue
                taken += center.row.id
                found.forEach { taken += it.first.id }
                groups += SimilarGroup(listOf(center.row) + found.map { it.first }, found.map { it.second })
            }
        }
        // Copies first: an image that has one belongs to it and not to something that merely looks alike.
        val pieces = crops.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
        gather { center, other ->
            likeness(center, other).takeIf { it == Likeness.COPY } ?: Likeness.CROP.takeIf { pieces[center.row.id]?.contains(other.row.id) == true }
        }
        gather { center, other -> likeness(center, other) }
        return groups.sortedByDescending { it.savings }
    }
}
