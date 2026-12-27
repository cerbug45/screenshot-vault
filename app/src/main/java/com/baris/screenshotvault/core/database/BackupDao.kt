package com.baris.screenshotvault.core.database

import com.baris.screenshotvault.domain.model.TagSource
import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import com.baris.screenshotvault.domain.model.TagKind

/** What a backup holds besides the images themselves. */
@Dao
interface BackupDao {
    /** Only what the user has corrected: everything else is read from the text again. */
    @Query("SELECT * FROM document WHERE isEdited = 1")
    suspend fun editedDocuments(): List<DocumentEntity>

    @Query("SELECT * FROM visual_analysis WHERE state = 'DONE'")
    suspend fun visualResults(): List<VisualAnalysisEntity>

    @Query("SELECT * FROM smart_album ORDER BY id")
    suspend fun albums(): List<SmartAlbumEntity>

    /** Joined or taken apart by the user. The rest is found again. */
    @Query("SELECT * FROM relation WHERE source = 'USER'")
    suspend fun decidedRelations(): List<RelationEntity>

    @Query("SELECT * FROM product ORDER BY id")
    suspend fun products(): List<ProductEntity>

    @Query("SELECT * FROM price_entry ORDER BY id")
    suspend fun prices(): List<PriceEntryEntity>

    @Query("SELECT * FROM trip ORDER BY id")
    suspend fun trips(): List<TripEntity>

    @Query("SELECT * FROM trip_item")
    suspend fun tripItems(): List<TripItemEntity>

    @Query("SELECT * FROM reminder ORDER BY id")
    suspend fun reminders(): List<ReminderEntity>

    @Query("SELECT `key` FROM dismissal ORDER BY `key`")
    suspend fun dismissals(): List<String>

    @Query("SELECT customName AS name, kind FROM tag WHERE `key` IS NULL ORDER BY id")
    suspend fun ownTags(): List<OwnTag>

    // Restoring. What is here already always wins.

    @Query("SELECT isEdited FROM document WHERE screenshotId = :id")
    suspend fun isEdited(id: Long): Boolean?

    @Query("DELETE FROM document WHERE screenshotId = :id")
    suspend fun deleteDocument(id: Long)

    @Insert
    suspend fun addDocument(document: DocumentEntity)

    @Query(
        "INSERT OR REPLACE INTO visual_analysis (screenshotId, version, attempts, state, subcategoryId, confidence, labels) " +
            "SELECT :id, :version, 1, 'DONE', :subcategoryId, :confidence, :labels WHERE NOT EXISTS " +
            "(SELECT 1 FROM visual_analysis WHERE screenshotId = :id AND state = 'DONE' AND version >= :version)",
    )
    suspend fun fillVisual(id: Long, version: Int, subcategoryId: Long?, confidence: Float?, labels: String?)

    @Query(
        "INSERT OR REPLACE INTO relation (firstId, secondId, kind, score, source, isRemoved) " +
            "SELECT :first, :second, :kind, 1, 'USER', :isRemoved WHERE NOT EXISTS " +
            "(SELECT 1 FROM relation WHERE firstId = :first AND secondId = :second AND source = 'USER')",
    )
    suspend fun fillRelation(first: Long, second: Long, kind: String, isRemoved: Boolean)

    @Query(
        "INSERT OR REPLACE INTO trip_item (tripId, screenshotId, source, isRemoved) SELECT :tripId, :image, :source, :isRemoved " +
            "WHERE NOT EXISTS (SELECT 1 FROM trip_item WHERE tripId = :tripId AND screenshotId = :image AND (source = 'USER' OR :source = 'AUTO'))",
    )
    suspend fun fillTripItem(tripId: Long, image: Long, source: TagSource, isRemoved: Boolean)

    @Insert
    suspend fun addAlbum(album: SmartAlbumEntity): Long

    @Insert
    suspend fun addProduct(product: ProductEntity): Long

    @Insert
    suspend fun addPrice(price: PriceEntryEntity): Long

    @Insert
    suspend fun addTrip(trip: TripEntity): Long

    @Insert
    suspend fun addReminder(reminder: ReminderEntity): Long

    @Insert
    suspend fun addTag(tag: TagEntity): Long

    @Query("UPDATE trip SET name = :name, startDay = :startDay, endDay = :endDay, isEdited = 1 WHERE id = :id AND isEdited = 0")
    suspend fun nameTrip(id: Long, name: String, startDay: Long, endDay: Long)

    @Query("INSERT OR IGNORE INTO dismissal (`key`) VALUES (:key)")
    suspend fun addDismissal(key: String)
}

/** A tag the user has made, also if it is on no image. */
data class OwnTag(val name: String, val kind: TagKind)
