package com.baris.screenshotvault.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import com.baris.screenshotvault.domain.model.TagSource
import kotlinx.coroutines.flow.Flow

/** How the library is put in order across images: tags, smart albums and relations. */
@Dao
interface OrganizerDao {
    // Tags

    /** Every tag that is on an image, and the user's own even if they are on none. */
    @Query(
        "SELECT t.id, t.`key`, t.customName, COUNT(l.screenshotId) AS images FROM tag t " +
            "LEFT JOIN screenshot_tag l ON l.tagId = t.id AND l.isRemoved = 0 " +
            "GROUP BY t.id HAVING images > 0 OR t.`key` IS NULL ORDER BY images DESC, t.id",
    )
    fun observeTags(): Flow<List<TagCount>>

    @Query(
        "SELECT s.id FROM screenshot_tag l JOIN screenshot s ON s.id = l.screenshotId " +
            "WHERE l.tagId = :tagId AND l.isRemoved = 0 ORDER BY s.dateAdded DESC, s.id DESC",
    )
    fun observeTagged(tagId: Long): Flow<List<Long>>

    @Query("SELECT id, `key`, customName, 0 AS images FROM tag WHERE `key` IS NULL ORDER BY id")
    suspend fun ownTags(): List<TagCount>

    @Query("UPDATE tag SET customName = :name WHERE id = :id AND `key` IS NULL")
    suspend fun writeTagName(id: Long, name: String)

    @Query(
        "UPDATE screenshot_tag SET isRemoved = 0, source = 'USER', confidence = NULL WHERE tagId = :into AND isRemoved = 1 " +
            "AND screenshotId IN (SELECT screenshotId FROM screenshot_tag WHERE tagId = :from AND isRemoved = 0)",
    )
    suspend fun reviveTagLinks(from: Long, into: Long)

    @Query("UPDATE OR IGNORE screenshot_tag SET tagId = :into WHERE tagId = :from")
    suspend fun moveTagLinks(from: Long, into: Long)

    /** Only the user's own: a built-in tag would come back with the next analysis. */
    @Query("DELETE FROM tag WHERE id = :id AND `key` IS NULL")
    suspend fun deleteTag(id: Long)

    /** Joins the tag with another one of that name, in any letter case, if there is one. */
    @Transaction
    suspend fun renameTag(id: Long, name: String) {
        val same = ownTags().firstOrNull { it.id != id && it.customName.equals(name, ignoreCase = true) }
        if (same == null) return writeTagName(id, name)
        reviveTagLinks(id, same.id)
        moveTagLinks(id, same.id)
        deleteTag(id)
        writeTagName(same.id, name)
    }

    // Smart albums

    @Query("SELECT * FROM smart_album ORDER BY createdAt DESC, id DESC")
    fun observeAlbums(): Flow<List<SmartAlbumEntity>>

    @Query("SELECT * FROM smart_album WHERE id = :id")
    fun observeAlbum(id: Long): Flow<SmartAlbumEntity?>

    @Insert
    suspend fun addAlbum(album: SmartAlbumEntity): Long

    @Query("UPDATE smart_album SET name = :name, rules = :rules WHERE id = :id")
    suspend fun changeAlbum(id: Long, name: String, rules: String)

    @Query("DELETE FROM smart_album WHERE id = :id")
    suspend fun deleteAlbum(id: Long)

    /** What the library has a lot of, for suggesting albums. */
    @Query("SELECT type AS name, COUNT(*) AS images FROM document WHERE type != 'NONE' GROUP BY type HAVING images >= :least ORDER BY images DESC LIMIT 6")
    fun observeDocumentTypes(least: Int): Flow<List<NameCount>>

    @Query("SELECT merchant AS name, COUNT(*) AS images FROM document WHERE merchant IS NOT NULL AND type IN ('RECEIPT', 'INVOICE', 'ORDER') GROUP BY merchant HAVING images >= :least ORDER BY images DESC LIMIT 4")
    fun observeMerchants(least: Int): Flow<List<NameCount>>

    @Query("SELECT `key` FROM dismissal")
    fun observeDismissals(): Flow<List<String>>

    @Query("INSERT OR IGNORE INTO dismissal (`key`) VALUES (:key)")
    suspend fun dismiss(key: String)

    // Relations. The smaller id always comes first.

    @Query(
        "SELECT secondId AS id, kind, score, source FROM relation WHERE firstId = :id AND isRemoved = 0 " +
            "UNION ALL SELECT firstId AS id, kind, score, source FROM relation WHERE secondId = :id AND isRemoved = 0 " +
            "ORDER BY score DESC, id DESC",
    )
    fun observeRelated(id: Long): Flow<List<RelatedImage>>

    @Query("SELECT firstId, secondId FROM relation WHERE isRemoved = 0")
    fun observeLinks(): Flow<List<Link>>

    @Query("INSERT OR REPLACE INTO relation (firstId, secondId, kind, score, source, isRemoved) VALUES (:first, :second, :kind, 1, 'USER', :isRemoved)")
    suspend fun decideRelation(first: Long, second: Long, kind: String, isRemoved: Boolean)

    @Query("DELETE FROM relation WHERE source = 'AUTO' AND isRemoved = 0")
    suspend fun deleteFoundRelations()

    @Query(
        "INSERT OR IGNORE INTO relation (firstId, secondId, kind, score, source, isRemoved) SELECT a.id, b.id, :kind, :score, 'AUTO', 0 " +
            "FROM screenshot a JOIN screenshot b ON b.id = :second WHERE a.id = :first",
    )
    suspend fun addFoundRelation(first: Long, second: Long, kind: String, score: Float)

    /** Replaces what analysis found; a pair the user joined or took apart stays as it is. */
    @Transaction
    suspend fun replaceFoundRelations(found: List<RelationEntity>) {
        deleteFoundRelations()
        found.forEach { addFoundRelation(it.firstId, it.secondId, it.kind, it.score) }
    }

    @Query(
        "SELECT s.id, s.extractedText AS text, s.dateModified, s.contentFormat = 'CAMERA_PHOTO' AS isPhoto, d.type, d.merchant, " +
            "d.day, d.endDay, d.totalMinor, d.currency, d.reference FROM screenshot s LEFT JOIN document d ON d.screenshotId = s.id " +
            "WHERE s.ocrStatus = 'COMPLETED' AND s.id > :after ORDER BY s.id LIMIT :limit",
    )
    suspend fun relationInputs(after: Long, limit: Int): List<RelationInput>

    /** How far reading has come, and whether anything has changed since. */
    @Query(
        "SELECT (SELECT COUNT(*) FROM screenshot WHERE ocrStatus IN ('PENDING', 'PROCESSING')) AS waiting, " +
            "(SELECT COUNT(*) FROM screenshot WHERE ocrStatus = 'COMPLETED') AS readImages, " +
            "(SELECT COALESCE(MAX(indexedAt), 0) FROM screenshot) AS latest, (SELECT COUNT(*) FROM document) AS documents, " +
            "(SELECT COALESCE(SUM(isEdited), 0) FROM document) AS edited",
    )
    fun observeReading(): Flow<ReadingState>
}

data class TagCount(val id: Long, val key: String?, val customName: String?, val images: Int)

data class NameCount(val name: String, val images: Int)

data class RelatedImage(val id: Long, val kind: String, val score: Float, val source: TagSource)

data class Link(val firstId: Long, val secondId: Long)

data class ReadingState(val waiting: Int, val readImages: Int, val latest: Long, val documents: Int, val edited: Int)

data class RelationInput(
    val id: Long,
    val text: String,
    val dateModified: Long,
    val isPhoto: Boolean,
    val type: String?,
    val merchant: String?,
    val day: Long?,
    val endDay: Long?,
    val totalMinor: Long?,
    val currency: String?,
    val reference: String?,
)
