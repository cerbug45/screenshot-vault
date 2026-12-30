package com.baris.screenshotvault.core.database

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

/** What analysis has found out about the images, beyond what the lists and the search need. */
@Dao
interface InsightDao {
    @Query("SELECT * FROM visual_analysis WHERE screenshotId = :id")
    fun observeVisual(id: Long): Flow<VisualAnalysisEntity?>

    /**
     * Finished images that nothing could be said about, or not surely, the surest last. Those the user has filed are
     * settled and left out.
     */
    @Query(
        "SELECT s.id FROM screenshot s JOIN visual_analysis v ON v.screenshotId = s.id AND v.state = 'DONE' " +
            "WHERE s.ocrStatus = 'COMPLETED' AND s.categoryIsManual = 0 " +
            "AND (s.categoryId IS NULL OR COALESCE(s.categoryConfidence, 0) < :sure) " +
            "ORDER BY s.categoryId IS NOT NULL, s.categoryConfidence, s.dateAdded DESC, s.id DESC LIMIT :limit",
    )
    fun observeUncertain(sure: Float, limit: Int): Flow<List<Long>>

    // Documents. The queue is every recognised text that the current rules have not read.

    @Query(
        "SELECT COUNT(*) FROM screenshot s LEFT JOIN document d ON d.screenshotId = s.id " +
            "WHERE s.ocrStatus = 'COMPLETED' AND (d.screenshotId IS NULL OR d.version < :version)",
    )
    fun observeUnreadCount(version: Int): Flow<Int>

    @Query(
        "SELECT s.id, s.extractedText, s.categoryId, s.subcategoryId FROM screenshot s " +
            "LEFT JOIN document d ON d.screenshotId = s.id " +
            "WHERE s.ocrStatus = 'COMPLETED' AND (d.screenshotId IS NULL OR d.version < :version) " +
            "ORDER BY s.id DESC LIMIT :limit",
    )
    suspend fun unreadTexts(version: Int, limit: Int): List<UnreadText>

    @Query("DELETE FROM document WHERE screenshotId = :id AND isEdited = 0")
    suspend fun forgetDocument(id: Long)

    /** Does nothing if the user has corrected the document, or the image is gone. */
    @Query(
        "INSERT OR IGNORE INTO document (screenshotId, version, type, confidence, merchant, day, minute, endDay, totalMinor, " +
            "currency, taxMinor, reference, place, items, spending, isEdited) " +
            "SELECT id, :version, :type, :confidence, :merchant, :day, :minute, :endDay, :totalMinor, :currency, :taxMinor, " +
            ":reference, :place, :items, :spending, :isEdited FROM screenshot WHERE id = :id",
    )
    suspend fun addDocument(
        id: Long, version: Int, type: String, confidence: Float, merchant: String?, day: Long?, minute: Int?, endDay: Long?,
        totalMinor: Long?, currency: String?, taxMinor: Long?, reference: String?, place: String?, items: String?,
        spending: String?, isEdited: Boolean,
    )

    /** What the user corrected stays as it is and only counts as read. */
    @Query("UPDATE document SET version = :version WHERE screenshotId = :id AND isEdited = 1")
    suspend fun markRead(id: Long, version: Int)

    @Transaction
    suspend fun saveReadings(readings: List<TextReading>) = readings.forEach {
        saveDocument(it.document)
        markRead(it.document.screenshotId, it.document.version)
        deleteFindings(it.document.screenshotId)
        it.findings.forEach { (kind, count) -> addFinding(it.document.screenshotId, kind, count) }
    }

    @Query("DELETE FROM sensitive_finding WHERE screenshotId = :id")
    suspend fun deleteFindings(id: Long)

    @Query("INSERT OR IGNORE INTO sensitive_finding (screenshotId, kind, count) SELECT id, :kind, :count FROM screenshot WHERE id = :id")
    suspend fun addFinding(id: Long, kind: String, count: Int)

    @Query("SELECT * FROM sensitive_finding WHERE screenshotId = :id")
    fun observeFindings(id: Long): Flow<List<SensitiveFindingEntity>>

    @Query("SELECT kind AS name, COUNT(*) AS images FROM sensitive_finding GROUP BY kind ORDER BY images DESC")
    fun observeFindingCounts(): Flow<List<NameCount>>

    @Query(
        "SELECT s.id FROM sensitive_finding f JOIN screenshot s ON s.id = f.screenshotId WHERE f.kind = :kind " +
            "ORDER BY s.dateAdded DESC, s.id DESC",
    )
    fun observeImagesWith(kind: String): Flow<List<Long>>

    @Transaction
    suspend fun saveDocument(it: DocumentEntity) {
        // What the user corrected only gives way to another correction.
        if (it.isEdited) deleteDocument(it.screenshotId) else forgetDocument(it.screenshotId)
        addDocument(
            it.screenshotId, it.version, it.type, it.confidence, it.merchant, it.day, it.minute, it.endDay, it.totalMinor,
            it.currency, it.taxMinor, it.reference, it.place, it.items, it.spending, it.isEdited,
        )
    }

    @Query("DELETE FROM document WHERE screenshotId = :id")
    suspend fun deleteDocument(id: Long)

    @Query("SELECT * FROM document WHERE screenshotId = :id")
    fun observeDocument(id: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM document WHERE screenshotId IN (:ids)")
    suspend fun documentsOf(ids: List<Long>): List<DocumentEntity>

    @Query("SELECT * FROM document WHERE type IN (:types)")
    suspend fun documentsOfTypes(types: List<String>): List<DocumentEntity>

    // Prints, for finding copies.

    @Query(
        "SELECT COUNT(*) FROM screenshot s LEFT JOIN image_print p ON p.screenshotId = s.id " +
            "WHERE p.screenshotId IS NULL OR p.version < :version",
    )
    fun observeUnprintedCount(version: Int): Flow<Int>

    @Query(
        "SELECT s.id, s.uri FROM screenshot s LEFT JOIN image_print p ON p.screenshotId = s.id " +
            "WHERE p.screenshotId IS NULL OR p.version < :version ORDER BY s.id DESC LIMIT :limit",
    )
    suspend fun unprinted(version: Int, limit: Int): List<UnprintedImage>

    /** Does nothing if the image is gone. */
    @Query(
        "INSERT OR REPLACE INTO image_print (screenshotId, version, state, hash, crops, color, sharpness) " +
            "SELECT id, :version, :state, :hash, :crops, :color, :sharpness FROM screenshot WHERE id = :id",
    )
    suspend fun savePrint(id: Long, version: Int, state: String, hash: Long?, crops: String?, color: Long?, sharpness: Float?)

    @Transaction
    suspend fun savePrints(prints: List<ImagePrintEntity>) = prints.forEach { savePrint(it.screenshotId, it.version, it.state, it.hash, it.crops, it.color, it.sharpness) }

    /** What was out of reach gets another chance. */
    @Query("UPDATE image_print SET version = 0 WHERE state = 'DEFERRED'")
    suspend fun retryDeferredPrints()

    @Query(
        "SELECT s.id, s.uri, p.hash, p.crops, p.color, p.sharpness, s.width, s.height, s.fileSize, " +
            "CASE WHEN s.dateModified > 0 THEN s.dateModified ELSE s.dateAdded END AS date, s.storageType, s.isFavorite, " +
            "s.contentFormat = 'CAMERA_PHOTO' AS isPhoto, s.categoryId, s.subcategoryId, d.type AS docType, " +
            "COALESCE(d.endDay, d.day) AS docDay, EXISTS (SELECT 1 FROM cloud_copy c WHERE c.screenshotId = s.id) AS isInCloud " +
            "FROM screenshot s LEFT JOIN image_print p ON p.screenshotId = s.id AND p.state = 'DONE' " +
            "LEFT JOIN document d ON d.screenshotId = s.id ORDER BY s.id",
    )
    fun observeStored(): Flow<List<StoredRow>>

    @Query("SELECT id, extractedText FROM screenshot WHERE id IN (:ids)")
    suspend fun texts(ids: List<Long>): List<TextRow>

    @Query("SELECT id, uri, storageType, fileSize FROM screenshot")
    suspend fun files(): List<FileRow>

    /** Images by the month they are from, as "2026-12". */
    @Query(
        "SELECT COALESCE(strftime('%Y-%m', (CASE WHEN dateModified > 0 THEN dateModified ELSE dateAdded END) / 1000, 'unixepoch', 'localtime'), '') AS name, " +
            "COUNT(*) AS images FROM screenshot GROUP BY name ORDER BY name",
    )
    fun observeMonths(): Flow<List<NameCount>>

    // Searches the user has made.

    @Query("SELECT `query` FROM search_history ORDER BY searchedAt DESC, id DESC LIMIT :limit")
    fun observeHistory(limit: Int): Flow<List<String>>

    @Query("INSERT OR REPLACE INTO search_history (`query`, searchedAt) VALUES (:query, :now)")
    suspend fun remember(query: String, now: Long)

    @Query("DELETE FROM search_history WHERE id NOT IN (SELECT id FROM search_history ORDER BY searchedAt DESC, id DESC LIMIT :keep)")
    suspend fun trimHistory(keep: Int)

    @Query("DELETE FROM search_history WHERE `query` = :query")
    suspend fun forgetSearch(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearHistory()
}

/** A recognised text that has not been read as a document. */
data class UnreadText(val id: Long, val extractedText: String, val categoryId: Long?, val subcategoryId: Long?)

data class UnprintedImage(val id: Long, val uri: String)

/** What tells how much room an image takes and whether it is worth it. The print is null until it has been taken. */
data class StoredRow(
    val id: Long,
    val uri: String,
    val hash: Long?,
    val crops: String?,
    val color: Long?,
    val sharpness: Float?,
    val width: Int,
    val height: Int,
    val fileSize: Long,
    val date: Long,
    val storageType: String,
    val isFavorite: Boolean,
    val isPhoto: Boolean,
    val categoryId: Long? = null,
    val subcategoryId: Long? = null,
    /** What the text is, and the last day it is about. */
    val docType: String? = null,
    val docDay: Long? = null,
    val isInCloud: Boolean = false,
)

data class TextRow(val id: Long, val extractedText: String)

/** An image and the file it comes from. */
data class FileRow(val id: Long, val uri: String, val storageType: String, val fileSize: Long)

/** What reading one text has brought: the document and how often each kind of sensitive information is in it. */
data class TextReading(val document: DocumentEntity, val findings: Map<String, Int>)
