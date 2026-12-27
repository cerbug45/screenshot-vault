package com.baris.screenshotvault.data.backup

import com.baris.screenshotvault.core.database.BackupDao
import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.OwnTag
import com.baris.screenshotvault.core.database.PriceEntryEntity
import com.baris.screenshotvault.core.database.ProductEntity
import com.baris.screenshotvault.core.database.RelationEntity
import com.baris.screenshotvault.core.database.ReminderEntity
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.database.SmartAlbumEntity
import com.baris.screenshotvault.core.database.TagEntity
import com.baris.screenshotvault.core.database.TripEntity
import com.baris.screenshotvault.core.database.TripItemEntity
import com.baris.screenshotvault.core.database.VisualAnalysisEntity
import javax.inject.Inject

/**
 * Everything in a backup that is not an image or part of its record. In a backup, an image is known by its number in the
 * manifest; [withImages] turns those numbers into this library's ids and back.
 */
internal data class Extras(
    val documents: List<DocumentEntity> = emptyList(),
    val visuals: List<VisualAnalysisEntity> = emptyList(),
    val albums: List<SmartAlbumEntity> = emptyList(),
    val relations: List<RelationEntity> = emptyList(),
    val products: List<ProductEntity> = emptyList(),
    val prices: List<PriceEntryEntity> = emptyList(),
    val trips: List<TripEntity> = emptyList(),
    val tripItems: List<TripItemEntity> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val dismissals: List<String> = emptyList(),
    val tags: List<OwnTag> = emptyList(),
) {
    /** What is about an image that [id] does not know is left out; what only refers to it stays, without the reference. */
    fun withImages(id: (Long) -> Long?): Extras = copy(
        documents = documents.mapNotNull { row -> id(row.screenshotId)?.let { row.copy(screenshotId = it) } },
        visuals = visuals.mapNotNull { row -> id(row.screenshotId)?.let { row.copy(screenshotId = it) } },
        relations = relations.mapNotNull { row ->
            val one = id(row.firstId) ?: return@mapNotNull null
            val two = id(row.secondId) ?: return@mapNotNull null
            // Two images of the backup can be one here.
            if (one == two) null else row.copy(firstId = minOf(one, two), secondId = maxOf(one, two))
        },
        products = products.map { it.copy(screenshotId = it.screenshotId?.let(id)) },
        prices = prices.map { it.copy(screenshotId = it.screenshotId?.let(id)) },
        tripItems = tripItems.mapNotNull { row -> id(row.screenshotId)?.let { row.copy(screenshotId = it) } },
        reminders = reminders.map { it.copy(screenshotId = it.screenshotId?.let(id)) },
        dismissals = dismissals.mapNotNull { withImages(it, id) },
    )

    private fun withImages(key: String, id: (Long) -> Long?): String? = when {
        key.startsWith(SIMILAR) -> {
            val images = key.removePrefix(SIMILAR).split(',').map { number -> number.toLongOrNull()?.let(id) ?: return null }
            SIMILAR + images.sorted().joinToString(",")
        }
        key.startsWith(DOCUMENT) -> number(key, DOCUMENT, id)
        else -> key
    }

    companion object {
        const val SIMILAR = "similar:"
        const val DOCUMENT = "reminder:doc:"
        const val PRODUCT = "reminder:product:"

        /** Swaps the number that follows [prefix]. Null if [id] does not know it. */
        fun number(key: String, prefix: String, id: (Long) -> Long?): String? {
            val rest = key.removePrefix(prefix)
            val new = rest.substringBefore(':').toLongOrNull()?.let(id) ?: return null
            return prefix + new + ":" + rest.substringAfter(':', "")
        }
    }
}

/** Reads the [Extras] of this library and adds those of a backup to it. */
class ExtrasStore @Inject constructor(private val dao: BackupDao, private val images: ScreenshotDao) {
    internal suspend fun read() = Extras(
        dao.editedDocuments(), dao.visualResults(), dao.albums(), dao.decidedRelations(), dao.products(), dao.prices(),
        dao.trips(), dao.tripItems(), dao.reminders(), dao.dismissals(), dao.ownTags(),
    )

    /**
     * Has to run in a transaction, with the image ids of this library already in [extras]. Nothing the user has done here
     * is replaced, and what the library already has is not added again. Returns how many albums, products, trips and
     * reminders are new.
     */
    internal suspend fun add(extras: Extras): Int {
        var added = 0
        extras.documents.forEach { document ->
            if (dao.isEdited(document.screenshotId) != true) {
                // Version 0 has the text read once more, which finds the sensitive information again and leaves this as it is.
                saveDocument(document.copy(version = 0, isEdited = true))
            }
        }
        extras.visuals.forEach { dao.fillVisual(it.screenshotId, it.version, it.subcategoryId, it.confidence, it.labels) }
        extras.relations.forEach { dao.fillRelation(it.firstId, it.secondId, it.kind, it.isRemoved) }
        extras.tags.forEach { if (images.customTagId(it.name, it.kind) == null) dao.addTag(TagEntity(key = null, customName = it.name, kind = it.kind)) }

        val albums = dao.albums().map { it.name to it.rules }.toMutableSet()
        extras.albums.forEach {
            if (albums.add(it.name to it.rules)) {
                dao.addAlbum(it.copy(id = 0))
                added++
            }
        }
        val products = HashMap<Long, Long>()
        added += addProducts(extras, products)
        added += addTrips(extras)
        val reminders = dao.reminders().map { it.title to it.createdAt }.toMutableSet()
        extras.reminders.forEach {
            if (reminders.add(it.title to it.createdAt)) {
                dao.addReminder(it.copy(id = 0, productId = it.productId?.let(products::get)))
                added++
            }
        }
        extras.dismissals.forEach { key ->
            val known = if (key.startsWith(Extras.PRODUCT)) Extras.number(key, Extras.PRODUCT, products::get) else key
            if (known != null) dao.addDismissal(known)
        }
        return added
    }

    private suspend fun saveDocument(it: DocumentEntity) {
        dao.deleteDocument(it.screenshotId)
        dao.addDocument(it)
    }

    /** Fills [ids] with where each product of the backup is now. */
    private suspend fun addProducts(extras: Extras, ids: MutableMap<Long, Long>): Int {
        var added = 0
        val here = dao.products().associateBy { it.name to it.createdAt }
        val prices = dao.prices().map { it.unique() }.toMutableSet()
        extras.products.forEach { product ->
            val same = here[product.name to product.createdAt]
            ids[product.id] = same?.id ?: dao.addProduct(product.copy(id = 0)).also { added++ }
        }
        extras.prices.forEach { price ->
            val row = price.copy(id = 0, productId = ids[price.productId] ?: return@forEach)
            if (prices.add(row.unique())) dao.addPrice(row)
        }
        return added
    }

    private fun PriceEntryEntity.unique() = listOf(productId, day, amountMinor, currency)

    /** A trip is the one here that has an image in common with it, or else the one with the same name and days. */
    private suspend fun addTrips(extras: Extras): Int {
        var added = 0
        val here = dao.trips()
        val tripsOf = dao.tripItems().filterNot { it.isRemoved }.groupBy({ it.screenshotId }, { it.tripId })
        val used = HashSet<Long>()
        extras.trips.forEach { trip ->
            val items = extras.tripItems.filter { it.tripId == trip.id }
            val shared = items.filterNot { it.isRemoved }.flatMap { tripsOf[it.screenshotId].orEmpty() }.firstOrNull { it !in used }
            val same = shared ?: here.firstOrNull { it.id !in used && it.name == trip.name && it.startDay == trip.startDay && it.endDay == trip.endDay }?.id
            val id = same ?: dao.addTrip(trip.copy(id = 0)).also { added++ }
            used += id
            if (same != null && trip.isEdited) dao.nameTrip(id, trip.name, trip.startDay, trip.endDay)
            items.forEach { dao.fillTripItem(id, it.screenshotId, it.source, it.isRemoved) }
        }
        return added
    }
}
