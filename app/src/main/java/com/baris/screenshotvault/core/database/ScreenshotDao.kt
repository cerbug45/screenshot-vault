package com.baris.screenshotvault.core.database

import com.baris.screenshotvault.domain.model.ImageTag
import com.baris.screenshotvault.core.category.AnalysisFusion
import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.core.category.FiledImage
import com.baris.screenshotvault.core.category.TextJudge
import com.baris.screenshotvault.core.category.FusedCategory
import com.baris.screenshotvault.core.vision.StoredLabels
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.TagKind
import com.baris.screenshotvault.domain.model.TagSource
import com.baris.screenshotvault.domain.model.Subcategory
import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ScreenshotDao {
    @Insert
    suspend fun insert(screenshot: ScreenshotEntity): Long

    /** The new record and its queue item's completion are one write, so a finished item is never imported again. */
    @Transaction
    suspend fun insertImported(screenshot: ScreenshotEntity, itemId: Long) {
        insert(screenshot)
        completeImportItem(itemId)
    }

    @Query("UPDATE import_item SET status = 'IMPORTED', error = NULL WHERE id = :itemId")
    suspend fun completeImportItem(itemId: Long)

    @Query("SELECT status FROM import_item WHERE id = :itemId")
    suspend fun importItemStatus(itemId: Long): String?

    @Query("SELECT COUNT(*) FROM import_item WHERE sourceUri = :uri AND status IN ('PREPARING', 'PENDING', 'PROCESSING', 'FAILED')")
    suspend fun queuedUses(uri: String): Int

    @Query("UPDATE screenshot SET sourceId = :sourceId WHERE id = :id")
    suspend fun setSource(id: Long, sourceId: Long?)

    @Query("SELECT COUNT(*) FROM screenshot")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM screenshot WHERE isFavorite = 1")
    fun observeFavoriteCount(): Flow<Int>

    /** Favorites filtering and both sort directions in one query, so Room observes a single statement. */
    @Query(
        // Lists do not show recognised text, so it is not loaded for thousands of rows.
        "SELECT id, uri, sourceId, displayName, mimeType, fileSize, width, height, dateAdded, dateModified, " +
            "indexedAt, '' AS extractedText, categoryId, categoryIsManual, isFavorite, ocrStatus, ocrError, " +
            "contentHash, storageType, ocrAttempts, subcategoryId, categoryConfidence, classifierVersion, contentFormat " +
            "FROM screenshot WHERE (:favoritesOnly = 0 OR isFavorite = 1) " +
            "AND (:categoryId = 0 OR categoryId = :categoryId) ORDER BY " +
            "CASE WHEN :newestFirst = 1 THEN dateAdded END DESC, CASE WHEN :newestFirst = 0 THEN dateAdded END ASC, " +
            "CASE WHEN :newestFirst = 1 THEN id END DESC, CASE WHEN :newestFirst = 0 THEN id END ASC",
    )
    fun observeAll(favoritesOnly: Boolean, newestFirst: Boolean, categoryId: Long = 0): Flow<List<ScreenshotEntity>>

    /** The newest few, without their text. */
    @Query(
        "SELECT id, uri, sourceId, displayName, mimeType, fileSize, width, height, dateAdded, dateModified, " +
            "indexedAt, '' AS extractedText, categoryId, categoryIsManual, isFavorite, ocrStatus, ocrError, " +
            "contentHash, storageType, ocrAttempts, subcategoryId, categoryConfidence, classifierVersion, contentFormat " +
            "FROM screenshot ORDER BY dateAdded DESC, id DESC LIMIT :limit",
    )
    fun observeRecent(limit: Int): Flow<List<ScreenshotEntity>>

    /** Without their text. */
    @Query(
        "SELECT id, uri, sourceId, displayName, mimeType, fileSize, width, height, dateAdded, dateModified, " +
            "indexedAt, '' AS extractedText, categoryId, categoryIsManual, isFavorite, ocrStatus, ocrError, " +
            "contentHash, storageType, ocrAttempts, subcategoryId, categoryConfidence, classifierVersion, contentFormat " +
            "FROM screenshot WHERE id IN (:ids)",
    )
    fun observeByIds(ids: List<Long>): Flow<List<ScreenshotEntity>>

    // Categories. The rows use fixed ids, so inserting them again changes nothing.

    @Query("INSERT OR IGNORE INTO category (id, `key`, customName, color, isCustom) VALUES (:id, :key, NULL, 0, 0)")
    suspend fun insertCategory(id: Long, key: String)

    @Transaction
    suspend fun ensureCategories() {
        CatalogCategory.entries.forEach { insertCategory(it.id, it.key) }
    }

    /** Newest first. Which of them to try now is up to the caller, so that failing ones cannot fill every batch. */
    @Query("SELECT id, uri FROM screenshot WHERE ocrStatus = 'COMPLETED' AND classifierVersion < :version ORDER BY id DESC")
    fun observeUnclassified(version: Int): Flow<List<QueuedImage>>

    @Query("SELECT id FROM screenshot WHERE ocrStatus = 'COMPLETED' AND classifierVersion < :version ORDER BY id DESC")
    suspend fun unclassified(version: Int): List<Long>

    /**
     * Writes one analysis, all of it or nothing. A category or subcategory the user chose, the user's tags and removed
     * tags stay; only the automatic tags still on the image are replaced. False, with nothing written, if the image
     * is gone or its text is no longer [text].
     */
    @Transaction
    suspend fun applyAnalysis(id: Long, text: String, result: AnalysisResult): Boolean {
        val row = findById(id) ?: return false
        if (row.ocrStatus != "COMPLETED" || row.extractedText != text) return false
        val visual = visualResult(id)
        // Looking at the picture may have shown more than its name does: a screenshot stays one.
        val format = if (row.contentFormat == ContentFormat.UNKNOWN) result.format else row.contentFormat
        val found = FusedCategory(result.categoryId, result.subcategoryId, result.confidence)
        val fused = if (result.isLearned) found else AnalysisFusion.fuse(found, visual?.subcategoryId, visual?.confidence, format, AnalysisFusion.isOnePicture(visual?.labels, text))
        writeAutomaticResult(id, fused.categoryId, fused.subcategoryId, fused.confidence)
        // How a text is read as a document depends on what the image was filed under, and that may only be known now.
        if (!row.categoryIsManual && fused.subcategoryId != row.subcategoryId) readAgain(id)
        fillContentFormat(id, result.format)
        deleteAutomaticTags(id)
        mergeTags(id, result.tags)
        setClassifierVersion(id, result.version)
        return true
    }

    /** The user's way back from a manual choice. A null [result] means there is no text to analyse yet. */
    @Transaction
    suspend fun resetToAutomatic(id: Long, text: String, result: AnalysisResult?) {
        writeCategory(id, null, manual = false)
        setClassifierVersion(id, 0)
        if (result != null) {
            applyAnalysis(id, text, result)
        } else {
            val seen = visualResult(id) ?: return
            val row = findById(id) ?: return
            val fused = AnalysisFusion.fuse(FusedCategory(null, null, null), seen.subcategoryId, seen.confidence, row.contentFormat, AnalysisFusion.isOnePicture(seen.labels, text))
            writeAutomaticResult(id, fused.categoryId, fused.subcategoryId, fused.confidence)
        }
    }

    @Query(
        "UPDATE screenshot SET categoryId = :categoryId, subcategoryId = :subcategoryId, " +
            "categoryConfidence = :confidence WHERE id = :id AND categoryIsManual = 0",
    )
    suspend fun writeAutomaticResult(id: Long, categoryId: Long?, subcategoryId: Long?, confidence: Float?)

    @Query("UPDATE screenshot SET classifierVersion = :version WHERE id = :id")
    suspend fun setClassifierVersion(id: Long, version: Int)

    @Query("DELETE FROM screenshot_tag WHERE screenshotId = :screenshotId AND source = 'AUTO' AND isRemoved = 0 " +
        "AND tagId NOT IN (SELECT id FROM tag WHERE `key` LIKE 'visual#_%' ESCAPE '#')")
    suspend fun deleteAutomaticTags(screenshotId: Long)

    /**
     * Never replaces a choice made by the user, even one made while the text was being classified.
     * A new category drops the subcategory and confidence that belonged to the old one.
     */
    @Query(
        "UPDATE screenshot SET " +
            "subcategoryId = CASE WHEN categoryId IS :categoryId THEN subcategoryId ELSE NULL END, " +
            "categoryConfidence = CASE WHEN categoryId IS :categoryId THEN categoryConfidence ELSE NULL END, " +
            "categoryId = :categoryId " +
            "WHERE id = :id AND categoryIsManual = 0 AND ocrStatus = 'COMPLETED'",
    )
    suspend fun setAutomaticCategory(id: Long, categoryId: Long)

    /** A changed category drops the subcategory. A manual choice has no confidence score. */
    @Query(
        "UPDATE screenshot SET " +
            "subcategoryId = CASE WHEN categoryId IS :categoryId THEN subcategoryId ELSE NULL END, " +
            "categoryConfidence = CASE WHEN :manual = 0 AND categoryId IS :categoryId THEN categoryConfidence ELSE NULL END, " +
            "categoryId = :categoryId, categoryIsManual = :manual WHERE id = :id",
    )
    suspend fun writeCategory(id: Long, categoryId: Long?, manual: Boolean)

    /** What the user has filed by hand, the latest first. [chars] is how much of the text is wanted. */
    @Query(
        "SELECT id, displayName, substr(extractedText, 1, :chars) AS head, categoryId, subcategoryId FROM screenshot " +
            "WHERE categoryIsManual = 1 AND categoryId IS NOT NULL ORDER BY id DESC LIMIT :limit",
    )
    fun observeFiledByHand(chars: Int, limit: Int): Flow<List<FiledRow>>

    /** The images analysis has filed or left alone, by id. */
    @Query(
        "SELECT id, displayName, substr(extractedText, 1, :chars) AS head, categoryId, subcategoryId FROM screenshot " +
            "WHERE id > :after AND categoryIsManual = 0 AND ocrStatus = 'COMPLETED' AND classifierVersion >= :version ORDER BY id LIMIT :limit",
    )
    suspend fun filedAutomatically(after: Long, chars: Int, version: Int, limit: Int): List<FiledRow>

    // Subcategories. Callers use the two set functions: they take the category from the subcategory itself.

    /** Writes nothing unless the image already has the subcategory's category. The user's choice locks both. */
    suspend fun setManualSubcategory(id: Long, subcategory: Subcategory): Boolean =
        writeManualSubcategory(id, subcategory.category.id, subcategory.id) > 0

    /** As above, and never on an image whose category the user chose. */
    suspend fun setAutomaticSubcategory(id: Long, subcategory: Subcategory): Boolean =
        writeAutomaticSubcategory(id, subcategory.category.id, subcategory.id) > 0

    @Query(
        "UPDATE screenshot SET subcategoryId = :subcategoryId, categoryIsManual = 1, categoryConfidence = NULL " +
            "WHERE id = :id AND categoryId = :categoryId",
    )
    suspend fun writeManualSubcategory(id: Long, categoryId: Long, subcategoryId: Long?): Int

    @Query(
        "UPDATE screenshot SET subcategoryId = :subcategoryId " +
            "WHERE id = :id AND categoryId = :categoryId AND categoryIsManual = 0 AND ocrStatus = 'COMPLETED'",
    )
    suspend fun writeAutomaticSubcategory(id: Long, categoryId: Long, subcategoryId: Long): Int

    @Query("SELECT categoryId, COUNT(*) AS count FROM screenshot WHERE categoryId IS NOT NULL GROUP BY categoryId")
    fun observeCategoryCounts(): Flow<List<CategoryCount>>

    @Query("SELECT * FROM screenshot WHERE id = :id")
    fun observeById(id: Long): Flow<ScreenshotEntity?>

    @Query("SELECT * FROM screenshot WHERE id = :id")
    suspend fun findById(id: Long): ScreenshotEntity?

    @Query("SELECT * FROM screenshot WHERE uri = :uri OR contentHash = :hash LIMIT 1")
    suspend fun findDuplicate(uri: String, hash: String): ScreenshotEntity?

    @Query("SELECT uri FROM screenshot")
    suspend fun allUris(): List<String>

    /** Records that may be removed without losing a choice of the user's. */
    @Query("SELECT id, uri FROM screenshot WHERE storageType = 'REFERENCE' AND isFavorite = 0 AND categoryIsManual = 0")
    suspend fun untouchedReferences(): List<IdUri>

    // A file that is reachable again is analysed again, since its format may not have been readable before.
    @Query("UPDATE screenshot SET uri = :uri, storageType = :storageType, classifierVersion = 0 WHERE id = :id")
    suspend fun relinkRow(id: Long, uri: String, storageType: String)

    @Transaction
    suspend fun relink(id: Long, uri: String, storageType: String) {
        relinkRow(id, uri, storageType)
        forgetVisual(id)
    }

    @Query("UPDATE screenshot SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("DELETE FROM screenshot WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** The row and its index entry go together. */
    @Transaction
    suspend fun deleteWithIndex(id: Long) {
        deleteIndex(id)
        deleteById(id)
    }

    // OCR queue. The queue is the screenshot table itself, so it survives restarts.

    @Query("SELECT id FROM screenshot WHERE ocrStatus = 'PENDING' ORDER BY dateAdded DESC, id DESC LIMIT 1")
    suspend fun nextPendingId(): Long?

    @Query("SELECT COUNT(*) FROM screenshot WHERE ocrStatus IN ('PENDING', 'PROCESSING')")
    suspend fun unfinishedCount(): Int

    /** Returns 0 if another run claimed it first or it was deleted. */
    @Query("UPDATE screenshot SET ocrStatus = 'PROCESSING', ocrAttempts = ocrAttempts + 1 WHERE id = :id AND ocrStatus = 'PENDING'")
    suspend fun claim(id: Long): Int

    /** Hands back an image whose processing was stopped by the system; that is not a failed attempt. */
    @Query("UPDATE screenshot SET ocrStatus = 'PENDING', ocrAttempts = ocrAttempts - 1 WHERE id = :id AND ocrStatus = 'PROCESSING'")
    suspend fun release(id: Long)

    /** Rows left in PROCESSING belong to a process that died. */
    @Query(
        "UPDATE screenshot SET ocrError = CASE WHEN ocrAttempts >= :maxAttempts THEN 'UNKNOWN' ELSE NULL END, " +
            "ocrStatus = CASE WHEN ocrAttempts >= :maxAttempts THEN 'FAILED' ELSE 'PENDING' END " +
            "WHERE ocrStatus = 'PROCESSING'",
    )
    suspend fun recoverInterrupted(maxAttempts: Int)

    @Query("UPDATE screenshot SET ocrStatus = 'FAILED', ocrError = :error WHERE id = :id AND ocrStatus = 'PROCESSING'")
    suspend fun markFailed(id: Long, error: String)

    @Query("UPDATE screenshot SET ocrStatus = 'PENDING', ocrError = NULL, ocrAttempts = 0 WHERE id = :id AND ocrStatus = 'FAILED'")
    suspend fun retry(id: Long)

    @Query("UPDATE screenshot SET ocrStatus = 'PENDING', ocrError = NULL, ocrAttempts = 0 WHERE ocrStatus = 'FAILED'")
    suspend fun retryAllFailed()

    @Query("UPDATE screenshot SET ocrStatus = 'PENDING', ocrAttempts = 0 WHERE ocrStatus = 'COMPLETED' AND uri IN (:uris)")
    suspend fun readAgain(uris: List<String>)

    /** What is known of an image stays until it has been read again. */
    @Query("UPDATE screenshot SET ocrStatus = 'PENDING', ocrError = NULL, ocrAttempts = 0 WHERE ocrStatus IN ('COMPLETED', 'FAILED')")
    suspend fun readAllAgain()

    /** A text that has changed is looked at for its category again. */
    @Query(
        "UPDATE screenshot SET classifierVersion = CASE WHEN extractedText = :text THEN classifierVersion ELSE 0 END, " +
            "extractedText = :text, ocrStatus = 'COMPLETED', ocrError = NULL, indexedAt = :now WHERE id = :id",
    )
    suspend fun markCompleted(id: Long, text: String, now: Long): Int

    @Query("INSERT INTO screenshot_fts (rowid, body) VALUES (:id, :body)")
    suspend fun insertIndex(id: Long, body: String)

    @Query("DELETE FROM screenshot_fts WHERE rowid = :id")
    suspend fun deleteIndex(id: Long)

    @Query("DELETE FROM document WHERE screenshotId = :id AND isEdited = 0")
    suspend fun forgetDocument(id: Long)

    /** The user's document stays, but the new text is looked through again. */
    @Query("UPDATE document SET version = 0 WHERE screenshotId = :id")
    suspend fun readAgain(id: Long)

    /** Saves the text and re-indexes it in one transaction. False if the screenshot was deleted meanwhile. */
    @Transaction
    suspend fun saveText(id: Long, text: String, indexBody: String, now: Long): Boolean {
        if (markCompleted(id, text, now) == 0) return false
        // What was read from the old text no longer holds, except what the user corrected.
        forgetDocument(id)
        readAgain(id)
        deleteIndex(id)
        insertIndex(id, indexBody)
        return true
    }

    /** [match] must come from SearchText.matchQuery, which quotes every term. It is bound, never concatenated. */
    @Query(
        "SELECT screenshot.* FROM screenshot_fts JOIN screenshot ON screenshot.id = screenshot_fts.rowid " +
            "WHERE screenshot_fts MATCH :match AND screenshot.ocrStatus = 'COMPLETED' " +
            "ORDER BY screenshot_fts.rank, screenshot.dateAdded DESC, screenshot.id DESC LIMIT :limit",
    )
    fun search(match: String, limit: Int): Flow<List<ScreenshotEntity>>

    @Query(
        "SELECT COUNT(*) AS total, " +
            "COALESCE(SUM(ocrStatus = 'COMPLETED'), 0) AS completed, " +
            "COALESCE(SUM(ocrStatus = 'FAILED'), 0) AS failed FROM screenshot",
    )
    fun observeOcrCounts(): Flow<OcrCounts>

    @Query(
        "SELECT COUNT(*) AS total, " +
            "COALESCE(SUM(ocrStatus = 'COMPLETED'), 0) AS completed, " +
            "COALESCE(SUM(ocrStatus = 'FAILED'), 0) AS failed FROM screenshot",
    )
    suspend fun ocrCounts(): OcrCounts

    // Visual analysis. Its queue is every read (or unreadable) screenshot without a current result.

    @Query(
        "SELECT s.id FROM screenshot s LEFT JOIN visual_analysis v ON v.screenshotId = s.id " +
            "WHERE s.ocrStatus IN ('COMPLETED', 'FAILED') AND (v.screenshotId IS NULL OR v.version < :version " +
            "OR (v.state NOT IN ('DONE', 'DEFERRED') AND v.attempts < :maxAttempts)) " +
            "ORDER BY CASE WHEN v.screenshotId IS NULL OR v.version < :version THEN 0 ELSE v.attempts END, s.id DESC " +
            "LIMIT :limit",
    )
    suspend fun visualQueue(version: Int, maxAttempts: Int, limit: Int): List<Long>

    /**
     * Images whose turn has not come yet. Failed ones wait for the next time analysis is asked for. Deferred ones must
     * not count either: work that finds nothing to do would then ask for itself again without end.
     */
    @Query(
        "SELECT COUNT(*) FROM screenshot s LEFT JOIN visual_analysis v ON v.screenshotId = s.id " +
            "WHERE s.ocrStatus IN ('COMPLETED', 'FAILED') " +
            "AND (v.screenshotId IS NULL OR v.version < :version OR v.state = 'PENDING')",
    )
    suspend fun untriedVisualCount(version: Int): Int

    /** Counted before the work starts, so an image that kills the process is not retried forever. */
    @Query(
        "INSERT OR REPLACE INTO visual_analysis (screenshotId, version, attempts, state, subcategoryId, confidence) " +
            "SELECT :id, :version, COALESCE((SELECT CASE WHEN version = :version THEN attempts ELSE 0 END " +
            "FROM visual_analysis WHERE screenshotId = :id), 0) + 1, 'PROCESSING', " +
            "(SELECT subcategoryId FROM visual_analysis WHERE screenshotId = :id), " +
            "(SELECT confidence FROM visual_analysis WHERE screenshotId = :id) FROM screenshot WHERE id = :id",
    )
    suspend fun claimVisual(id: Long, version: Int)

    /** Stopped by the system, which is not a failed attempt. */
    @Query("UPDATE visual_analysis SET state = 'PENDING', attempts = attempts - 1 WHERE screenshotId = :id AND state = 'PROCESSING'")
    suspend fun releaseVisual(id: Long)

    @Query("UPDATE visual_analysis SET state = 'FAILED' WHERE screenshotId = :id")
    suspend fun failVisual(id: Long)

    /** The file is out of reach for now. That is not a failed attempt, and the image waits to be asked for again. */
    @Query("UPDATE visual_analysis SET state = 'DEFERRED', attempts = attempts - 1 WHERE screenshotId = :id")
    suspend fun deferVisual(id: Long)

    @Query("UPDATE visual_analysis SET state = 'PENDING' WHERE state = 'DEFERRED'")
    suspend fun resumeDeferredVisual()

    /** Asked for by the user, so earlier attempts no longer count. */
    @Query("UPDATE visual_analysis SET state = 'PENDING', attempts = 0 WHERE state IN ('FAILED', 'DEFERRED')")
    suspend fun retryFailedVisual()

    @Query(
        "UPDATE visual_analysis SET state = 'PENDING', attempts = 0 " +
            "WHERE screenshotId = :id AND state IN ('FAILED', 'DEFERRED')",
    )
    suspend fun retryVisual(id: Long)

    /** Rows left in PROCESSING belong to a process that died. */
    @Query(
        "UPDATE visual_analysis SET state = CASE WHEN attempts >= :maxAttempts THEN 'FAILED' ELSE 'PENDING' END " +
            "WHERE state = 'PROCESSING'",
    )
    suspend fun recoverInterruptedVisual(maxAttempts: Int)

    @Query("DELETE FROM visual_analysis WHERE screenshotId = :id")
    suspend fun forgetVisual(id: Long)

    @Query("SELECT subcategoryId, confidence, labels FROM visual_analysis WHERE screenshotId = :id")
    suspend fun visualResult(id: Long): VisualResult?

    @Query(
        "UPDATE visual_analysis SET state = 'DONE', version = :version, subcategoryId = :subcategoryId, " +
            "confidence = :confidence WHERE screenshotId = :id",
    )
    suspend fun finishVisual(id: Long, version: Int, subcategoryId: Long?, confidence: Float?)

    /**
     * What an earlier version made of labels that are still there. The images need not be opened again for them, except for
     * screens from before the pictures in them were looked at one by one.
     */
    @Query(
        "SELECT v.screenshotId AS id, v.labels AS labels FROM visual_analysis v JOIN screenshot s ON s.id = v.screenshotId " +
            "WHERE v.state = 'DONE' AND v.version < :version AND v.labels IS NOT NULL " +
            "AND (s.contentFormat != 'SCREENSHOT' OR v.labels LIKE '%@share:%') LIMIT :limit",
    )
    suspend fun outdatedLabels(version: Int, limit: Int): List<SeenLabels>

    @Query("UPDATE visual_analysis SET labels = :labels WHERE screenshotId = :id")
    suspend fun setVisualLabels(id: Long, labels: String)

    @Query(
        "DELETE FROM screenshot_tag WHERE screenshotId = :screenshotId AND source = 'AUTO' AND isRemoved = 0 " +
            "AND tagId IN (SELECT id FROM tag WHERE `key` LIKE 'visual#_%' ESCAPE '#')",
    )
    suspend fun deleteVisualTags(screenshotId: Long)

    /**
     * Writes one visual result, all of it or nothing. Tags and categories the user decided on stay. If the text has
     * not been classified yet, the category is left to that step, which reads this result.
     */
    @Transaction
    suspend fun saveVisual(
        id: Long, version: Int, subcategoryId: Long?, confidence: Float?, tags: List<TagOnImage>, judge: TextJudge = TextJudge.Plain,
    ) {
        val row = findById(id) ?: return
        val before = visualResult(id)
        finishVisual(id, version, subcategoryId, confidence)
        deleteVisualTags(id)
        mergeTags(id, tags)
        val read = row.ocrStatus == "COMPLETED"
        if (read && row.classifierVersion < CategoryClassifier.VERSION) return
        val found = if (read) judge.judge(row.displayName, row.extractedText, StoredLabels.inside(before?.labels)) else null
        val fused = if (found?.isLearned == true) found.category
        else AnalysisFusion.fuse(found?.category ?: FusedCategory(null, null, null), subcategoryId, confidence, row.contentFormat, AnalysisFusion.isOnePicture(before?.labels, row.extractedText))
        // Without a category to give, only one that came from an earlier look at the image is taken back.
        val wasVisual = before?.subcategoryId != null && before.subcategoryId == row.subcategoryId
        if (fused.categoryId == null && !wasVisual) return
        writeAutomaticResult(id, fused.categoryId, fused.subcategoryId, fused.confidence)
        // What kind of document a text is depends on what the image is filed under.
        if (read && !row.categoryIsManual && fused.subcategoryId != row.subcategoryId) readAgain(id)
    }

    @Query(
        "SELECT COUNT(*) AS total, " +
            "COALESCE(SUM(v.state = 'DONE' AND v.version >= :version), 0) AS done, " +
            "COALESCE(SUM(v.state IN ('FAILED', 'DEFERRED')), 0) AS failed " +
            "FROM screenshot s LEFT JOIN visual_analysis v ON v.screenshotId = s.id",
    )
    fun observeVisualCounts(version: Int): Flow<VisualCounts>

    @Query(
        "SELECT COUNT(*) AS total, " +
            "COALESCE(SUM(v.state = 'DONE' AND v.version >= :version), 0) AS done, " +
            "COALESCE(SUM(v.state IN ('FAILED', 'DEFERRED')), 0) AS failed " +
            "FROM screenshot s LEFT JOIN visual_analysis v ON v.screenshotId = s.id",
    )
    suspend fun visualCounts(version: Int): VisualCounts

    // Search.

    @Query(
        "SELECT screenshot.id FROM screenshot_fts JOIN screenshot ON screenshot.id = screenshot_fts.rowid " +
            "WHERE screenshot_fts MATCH :match AND screenshot.ocrStatus = 'COMPLETED' " +
            "ORDER BY screenshot_fts.rank, screenshot.dateAdded DESC, screenshot.id DESC",
    )
    fun searchIds(match: String): Flow<List<Long>>

    /** One pass over the tags for the whole library. A removed tag is left out; group_concat skips nulls. */
    @Query(
        "SELECT s.id, s.categoryId, s.subcategoryId, s.categoryIsManual, s.contentFormat, s.dateAdded, " +
            "group_concat(t.`key`, ' ') AS tagKeys, group_concat(t.customName, char(10)) AS tagNames, " +
            "group_concat(CASE WHEN l.source = 'USER' THEN t.`key` END, ' ') AS ownTagKeys, v.labels AS labels, " +
            "s.dateModified, s.fileSize, s.isFavorite, d.type AS docType, d.day AS docDay, d.merchant AS merchant " +
            "FROM screenshot s LEFT JOIN screenshot_tag l ON l.screenshotId = s.id AND l.isRemoved = 0 " +
            "LEFT JOIN tag t ON t.id = l.tagId LEFT JOIN visual_analysis v ON v.screenshotId = s.id " +
            "LEFT JOIN document d ON d.screenshotId = s.id GROUP BY s.id",
    )
    fun observeSearchMeta(): Flow<List<SearchMeta>>

    @Query("SELECT * FROM screenshot WHERE id IN (:ids)")
    suspend fun findByIds(ids: List<Long>): List<ScreenshotEntity>

    // Backup and restore. Restoring only fills gaps: nothing the user chose here is replaced.

    /** One transaction around [body]: all of its writes are kept, or none. */
    @Transaction
    suspend fun inTransaction(body: TransactionBody) = body.run()

    @Query(
        "SELECT tag.`key` AS `key`, tag.customName AS customName, tag.kind AS kind, screenshot_tag.source AS source, " +
            "screenshot_tag.confidence AS confidence, screenshot_tag.isRemoved AS isRemoved " +
            "FROM screenshot_tag JOIN tag ON tag.id = screenshot_tag.tagId " +
            "WHERE screenshot_tag.screenshotId = :screenshotId ORDER BY tag.id",
    )
    suspend fun tagsOf(screenshotId: Long): List<TagOnImage>

    @Query("SELECT treeUri FROM source WHERE id = :id")
    suspend fun albumUri(id: Long): String?

    @Query("SELECT id FROM source WHERE treeUri = :treeUri AND accessState != 'HIDDEN'")
    suspend fun albumId(treeUri: String): Long?

    @Query("SELECT id FROM tag WHERE `key` = :key")
    suspend fun builtInTagId(key: String): Long?

    @Query("SELECT id FROM tag WHERE `key` IS NULL AND customName = :name AND kind = :kind ORDER BY id LIMIT 1")
    suspend fun customTagId(name: String, kind: TagKind): Long?

    @Insert
    suspend fun insertTag(tag: TagEntity): Long

    /** -1 if the image already has this tag, removed or not. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTagLink(link: ScreenshotTagEntity): Long

    /** Only an automatic tag that is still on the image gives way to what the user decided. */
    @Query(
        "UPDATE screenshot_tag SET source = :source, confidence = :confidence, isRemoved = :isRemoved " +
            "WHERE screenshotId = :screenshotId AND tagId = :tagId AND source = 'AUTO' AND isRemoved = 0",
    )
    suspend fun applyUserDecision(screenshotId: Long, tagId: Long, source: TagSource, confidence: Float?, isRemoved: Boolean)

    @Transaction
    suspend fun mergeTags(screenshotId: Long, tags: List<TagOnImage>) {
        // Removals first, then the user's own tags, so that they win if the list names a tag twice.
        tags.sortedBy { if (it.isRemoved) 0 else if (it.source == TagSource.USER) 1 else 2 }.forEach {
            val key = it.key
            val tagId = (if (key != null) builtInTagId(key) else customTagId(it.customName!!, it.kind))
                ?: insertTag(TagEntity(key = key, customName = it.customName, kind = it.kind))
            val added = insertTagLink(ScreenshotTagEntity(screenshotId, tagId, it.source, it.confidence, it.isRemoved))
            if (added == -1L && (it.isRemoved || it.source == TagSource.USER)) {
                applyUserDecision(screenshotId, tagId, it.source, it.confidence, it.isRemoved)
            }
        }
    }

    // Tags on the detail screen. Removed ones are listed too, so that they can be brought back.

    @Query(
        "SELECT tag.id AS tagId, tag.`key` AS `key`, tag.customName AS customName, screenshot_tag.source AS source, " +
            "screenshot_tag.isRemoved AS isRemoved FROM screenshot_tag JOIN tag ON tag.id = screenshot_tag.tagId " +
            "WHERE screenshot_tag.screenshotId = :screenshotId ORDER BY tag.id",
    )
    fun observeTags(screenshotId: Long): Flow<List<ImageTag>>

    @Query(
        "SELECT tag.id AS tagId, tag.`key` AS `key`, tag.customName AS customName, screenshot_tag.source AS source, " +
            "screenshot_tag.isRemoved AS isRemoved FROM screenshot_tag JOIN tag ON tag.id = screenshot_tag.tagId " +
            "WHERE screenshot_tag.screenshotId = :screenshotId ORDER BY tag.id",
    )
    suspend fun imageTags(screenshotId: Long): List<ImageTag>

    /** What the user decides about a tag already on the image, whoever put it there. */
    @Query(
        "UPDATE screenshot_tag SET source = 'USER', confidence = NULL, isRemoved = :isRemoved " +
            "WHERE screenshotId = :screenshotId AND tagId = :tagId",
    )
    suspend fun setTagState(screenshotId: Long, tagId: Long, isRemoved: Boolean)

    /** A name the image already has, in any letter case, brings that tag back instead of adding a second one. */
    @Transaction
    suspend fun addUserTag(screenshotId: Long, name: String) {
        if (findById(screenshotId) == null) return
        val existing = imageTags(screenshotId).firstOrNull { it.customName.equals(name, ignoreCase = true) }
        if (existing != null) {
            if (existing.isRemoved) setTagState(screenshotId, existing.tagId, false)
            return
        }
        val tagId = customTagId(name, TagKind.TOPIC)
            ?: insertTag(TagEntity(key = null, customName = name, kind = TagKind.TOPIC))
        insertTagLink(ScreenshotTagEntity(screenshotId, tagId, TagSource.USER, null, false))
    }

    /** Fills an existing record from a backup, all of it or nothing. */
    @Transaction
    suspend fun mergeRestored(
        id: Long, categoryId: Long?, manual: Boolean, subcategoryId: Long?, confidence: Float?, version: Int,
        format: ContentFormat, albumId: Long?, text: String?, indexBody: String?, tags: List<TagOnImage>,
    ) {
        val row = findById(id) ?: return
        if (categoryId != null) {
            if (manual) {
                restoreManualCategory(id, categoryId, subcategoryId, version)
            } else {
                restoreAutomaticCategory(id, categoryId, subcategoryId, confidence, version)
            }
        }
        fillContentFormat(id, format)
        if (row.sourceId == null && albumId != null) setSource(id, albumId)
        // A current analysis of this image stands: the backup's automatic tags would bring back outdated ones.
        val analysed = row.ocrStatus == "COMPLETED" && row.classifierVersion >= CategoryClassifier.VERSION
        mergeTags(id, if (analysed) tags.filterNot { it.source == TagSource.AUTO && !it.isRemoved } else tags)
        if (row.ocrStatus != "COMPLETED" && text != null && indexBody != null) {
            saveText(id, text, indexBody, System.currentTimeMillis())
        }
    }

    /** A record from a backup is written whole or not at all. */
    @Transaction
    suspend fun insertRestored(row: ScreenshotEntity, text: String?, indexBody: String?, tags: List<TagOnImage>): Long {
        val id = insert(row)
        if (text != null && indexBody != null) saveText(id, text, indexBody, System.currentTimeMillis())
        mergeTags(id, tags)
        return id
    }

    @Query(
        "UPDATE screenshot SET " +
            "subcategoryId = CASE WHEN :subcategoryId IS NULL AND categoryId IS :categoryId THEN subcategoryId ELSE :subcategoryId END, " +
            "categoryId = :categoryId, categoryIsManual = 1, categoryConfidence = NULL, classifierVersion = :version " +
            "WHERE id = :id AND categoryIsManual = 0",
    )
    suspend fun restoreManualCategory(id: Long, categoryId: Long, subcategoryId: Long?, version: Int)

    @Query(
        "UPDATE screenshot SET categoryId = :categoryId, subcategoryId = :subcategoryId, " +
            "categoryConfidence = :confidence, classifierVersion = :version " +
            "WHERE id = :id AND categoryId IS NULL AND categoryIsManual = 0",
    )
    suspend fun restoreAutomaticCategory(id: Long, categoryId: Long, subcategoryId: Long?, confidence: Float?, version: Int)

    @Query("UPDATE screenshot SET contentFormat = :format WHERE id = :id AND contentFormat = 'UNKNOWN'")
    suspend fun fillContentFormat(id: Long, format: ContentFormat)
}


data class IdUri(val id: Long, val uri: String)

/** An interface, not a lambda type, so that Room can generate the override. */
fun interface TransactionBody {
    suspend fun run()
}

data class OcrCounts(val total: Int, val completed: Int, val failed: Int)

/** The URI is part of the queue so that relinking an image counts as a change. */
data class QueuedImage(val id: Long, val uri: String)

data class AnalysisResult(
    val categoryId: Long?,
    val subcategoryId: Long?,
    val confidence: Float?,
    val format: ContentFormat,
    val tags: List<TagOnImage>,
    val version: Int,
    /** From what the user has filed by hand, which what the image shows does not overrule. */
    val isLearned: Boolean = false,
)

data class SeenLabels(val id: Long, val labels: String)

/** An image with the beginning of its text and where it is filed. */
data class FiledRow(val id: Long, val displayName: String, val head: String, val categoryId: Long?, val subcategoryId: Long?) {
    /** Only for one that is filed. */
    fun toFiledImage() = FiledImage(displayName, head, checkNotNull(categoryId), subcategoryId)
}

data class CategoryCount(val categoryId: Long, val count: Int)

/** A tag as it is on one image. Exactly one of [key] and [customName] is set. */
data class TagOnImage(
    val key: String?,
    val customName: String?,
    val kind: TagKind,
    val source: TagSource,
    val confidence: Float?,
    val isRemoved: Boolean,
)
