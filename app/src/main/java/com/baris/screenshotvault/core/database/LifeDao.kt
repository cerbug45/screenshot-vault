package com.baris.screenshotvault.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

/** Purchases, products and trips: what the documents in the archive are about. */
@Dao
interface LifeDao {
    @Query("SELECT * FROM document WHERE type IN (:types)")
    fun observeDocuments(types: List<String>): Flow<List<DocumentEntity>>

    /** Bills that belong to a payment, and the other way round. */
    @Query(
        "SELECT r.firstId, r.secondId FROM relation r JOIN document a ON a.screenshotId = r.firstId JOIN document b ON b.screenshotId = r.secondId " +
            "WHERE r.kind = 'DOCUMENT' AND r.isRemoved = 0 AND ((a.type = 'PAYMENT') != (b.type = 'PAYMENT'))",
    )
    fun observePayments(): Flow<List<Link>>

    // Products

    @Query("SELECT * FROM product ORDER BY createdAt DESC, id DESC")
    fun observeProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM product WHERE id = :id")
    fun observeProduct(id: Long): Flow<ProductEntity?>

    @Insert
    suspend fun addProduct(product: ProductEntity): Long

    @Query(
        "UPDATE product SET name = :name, brand = :brand, model = :model, day = :day, priceMinor = :priceMinor, currency = :currency, " +
            "warrantyMonths = :warrantyMonths, targetMinor = :targetMinor WHERE id = :id",
    )
    suspend fun changeProduct(
        id: Long, name: String, brand: String?, model: String?, day: Long?, priceMinor: Long?, currency: String?, warrantyMonths: Int?, targetMinor: Long?,
    )

    @Query("DELETE FROM product WHERE id = :id")
    suspend fun deleteProduct(id: Long)

    @Query("SELECT * FROM price_entry WHERE productId = :productId ORDER BY day, id")
    fun observePrices(productId: Long): Flow<List<PriceEntryEntity>>

    /** The latest price of each product. */
    @Query("SELECT p.* FROM price_entry p WHERE p.id = (SELECT q.id FROM price_entry q WHERE q.productId = p.productId ORDER BY q.day DESC, q.id DESC LIMIT 1)")
    fun observeLatestPrices(): Flow<List<PriceEntryEntity>>

    @Insert
    suspend fun addPrice(price: PriceEntryEntity): Long

    @Query("DELETE FROM price_entry WHERE id = :id")
    suspend fun deletePrice(id: Long)

    // Trips

    @Query("SELECT * FROM trip ORDER BY startDay DESC, id DESC")
    fun observeTrips(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trip WHERE id = :id")
    fun observeTrip(id: Long): Flow<TripEntity?>

    @Query("SELECT * FROM trip")
    suspend fun trips(): List<TripEntity>

    @Query("SELECT * FROM trip_item")
    suspend fun tripItems(): List<TripItemEntity>

    @Query("SELECT * FROM trip_item WHERE isRemoved = 0")
    fun observeTripItems(): Flow<List<TripItemEntity>>

    @Insert
    suspend fun addTrip(trip: TripEntity): Long

    @Query("UPDATE trip SET name = :name, startDay = :startDay, endDay = :endDay, isEdited = :isEdited WHERE id = :id")
    suspend fun changeTrip(id: Long, name: String, startDay: Long, endDay: Long, isEdited: Boolean)

    @Query("DELETE FROM trip WHERE id = :id")
    suspend fun deleteTrip(id: Long)

    @Query("INSERT OR IGNORE INTO trip_item (tripId, screenshotId, source, isRemoved) SELECT :tripId, id, 'AUTO', 0 FROM screenshot WHERE id = :screenshotId")
    suspend fun addFoundItem(tripId: Long, screenshotId: Long)

    @Query("INSERT OR REPLACE INTO trip_item (tripId, screenshotId, source, isRemoved) VALUES (:tripId, :screenshotId, 'USER', :isRemoved)")
    suspend fun decideItem(tripId: Long, screenshotId: Long, isRemoved: Boolean)

    /** Automatic items whose document has changed its date or kind. */
    @Query("DELETE FROM trip_item WHERE tripId = :tripId AND source = 'AUTO' AND isRemoved = 0 AND screenshotId NOT IN (:keep)")
    suspend fun dropFoundItems(tripId: Long, keep: List<Long>)

    @Transaction
    suspend fun saveTrips(found: List<Pair<TripEntity, List<Long>>>, obsolete: List<Long>) {
        obsolete.forEach { deleteTrip(it) }
        found.forEach { (trip, images) ->
            val id = if (trip.id == 0L) addTrip(trip) else trip.id.also { changeTrip(it, trip.name, trip.startDay, trip.endDay, trip.isEdited) }
            dropFoundItems(id, images)
            images.forEach { addFoundItem(id, it) }
        }
    }

    /** Photos taken in these days, by when their file was made. */
    @Query(
        "SELECT id FROM screenshot WHERE contentFormat = 'CAMERA_PHOTO' AND dateModified >= :from AND dateModified < :until ORDER BY dateModified LIMIT 500",
    )
    fun observePhotosBetween(from: Long, until: Long): Flow<List<Long>>
}
