package com.baris.screenshotvault.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

private const val OPEN = "('PREPARING', 'PENDING', 'PROCESSING')"
private const val NEEDED = "('PREPARING', 'PENDING', 'PROCESSING', 'FAILED')"
private const val RETRYABLE = "(error IS NULL OR error NOT IN ('UNSUPPORTED_TYPE', 'CORRUPT'))"
private const val SETTLED = "('IMPORTED', 'DUPLICATE', 'CANCELLED')"

/** The persistent import queue and the folders the user has picked. */
@Dao
interface ImportDao {
    @Insert
    suspend fun insertBatch(batch: ImportBatchEntity): Long

    @Insert
    suspend fun insertItems(items: List<ImportItemEntity>)

    /** The batch and everything in it appear together, or not at all. */
    @Transaction
    suspend fun create(batch: ImportBatchEntity, items: List<ImportItemEntity>) {
        val id = insertBatch(batch)
        insertItems(items.map { it.copy(batchId = id) })
    }

    @Query("SELECT * FROM import_batch WHERE id = :id")
    suspend fun batch(id: Long): ImportBatchEntity?

    @Query("SELECT * FROM import_item WHERE id = :id")
    suspend fun item(id: Long): ImportItemEntity?

    @Query(
        "SELECT import_item.* FROM import_item JOIN import_batch ON import_batch.id = import_item.batchId " +
            "WHERE import_batch.state = 'PREPARING' AND import_item.status = 'PREPARING' ORDER BY import_item.id",
    )
    suspend fun preparingItems(): List<ImportItemEntity>

    @Query(
        "UPDATE import_item SET status = 'PENDING', stagedUri = :stagedUri, displayName = :name, error = NULL " +
            "WHERE id = :id AND status = 'PREPARING'",
    )
    suspend fun markPrepared(id: Long, stagedUri: String?, name: String?): Int

    @Query("UPDATE import_item SET status = 'FAILED', error = :error WHERE id = :id AND status = 'PREPARING'")
    suspend fun failPreparation(id: Long, error: String)

    @Query(
        "UPDATE import_batch SET state = 'ACTIVE' WHERE state = 'PREPARING' AND NOT EXISTS " +
            "(SELECT 1 FROM import_item WHERE batchId = import_batch.id AND status = 'PREPARING')",
    )
    suspend fun activatePrepared()

    /** Items that have already failed wait behind those not yet tried. */
    @Query(
        "SELECT import_item.* FROM import_item JOIN import_batch ON import_batch.id = import_item.batchId " +
            "WHERE import_batch.state = 'ACTIVE' AND import_item.status = 'PENDING' " +
            "ORDER BY import_item.attempts, import_item.id LIMIT 1",
    )
    suspend fun nextItem(): ImportItemEntity?

    @Query("UPDATE import_item SET status = 'PROCESSING', attempts = attempts + 1 WHERE id = :id AND status = 'PENDING'")
    suspend fun claim(id: Long): Int

    /** Stopped by the system, or out of space: not an attempt. */
    @Query("UPDATE import_item SET status = 'PENDING', attempts = attempts - 1 WHERE id = :id AND status = 'PROCESSING'")
    suspend fun release(id: Long)

    /** Items left in PROCESSING belong to a process that died. */
    @Query(
        "UPDATE import_item SET error = CASE WHEN attempts >= :maxAttempts THEN 'UNKNOWN' ELSE error END, " +
            "status = CASE WHEN attempts >= :maxAttempts THEN 'FAILED' ELSE 'PENDING' END WHERE status = 'PROCESSING'",
    )
    suspend fun recoverInterrupted(maxAttempts: Int)

    @Query("UPDATE import_item SET status = 'DUPLICATE', error = NULL WHERE id = :id AND status = 'PROCESSING'")
    suspend fun markDuplicate(id: Long)

    @Query(
        "UPDATE import_item SET error = :error, " +
            "status = CASE WHEN attempts >= :maxAttempts THEN 'FAILED' ELSE 'PENDING' END " +
            "WHERE id = :id AND status = 'PROCESSING'",
    )
    suspend fun markFailed(id: Long, error: String, maxAttempts: Int)

    @Query("DELETE FROM import_item WHERE id = :id")
    suspend fun deleteItem(id: Long)

    @Query("UPDATE import_batch SET state = 'PAUSED' WHERE id = :id AND state IN ('PREPARING', 'ACTIVE')")
    suspend fun pause(id: Long)

    /** Batches that ran out of space before every file was secured go back to preparing. */
    @Query(
        "UPDATE import_batch SET state = 'PREPARING' WHERE state = 'PAUSED' AND id IN " +
            "(SELECT batchId FROM import_item WHERE status = 'PREPARING')",
    )
    suspend fun resumePausedPreparation()

    @Query("UPDATE import_batch SET state = 'ACTIVE' WHERE state = 'PAUSED'")
    suspend fun resumePausedProcessing()

    @Transaction
    suspend fun resumePaused() {
        resumePausedPreparation()
        resumePausedProcessing()
    }

    @Query(
        "UPDATE import_batch SET state = 'DONE' WHERE state = 'ACTIVE' AND NOT EXISTS " +
            "(SELECT 1 FROM import_item WHERE batchId = import_batch.id AND status IN $OPEN)",
    )
    suspend fun finishBatches()

    @Query(
        "UPDATE import_item SET status = 'CANCELLED' WHERE status IN $OPEN AND batchId IN " +
            "(SELECT id FROM import_batch WHERE state IN ('PREPARING', 'ACTIVE', 'PAUSED'))",
    )
    suspend fun cancelItems()

    @Query("UPDATE import_batch SET state = 'CANCELLED' WHERE state IN ('PREPARING', 'ACTIVE', 'PAUSED')")
    suspend fun cancelBatches()

    @Transaction
    suspend fun cancelAll() {
        cancelItems()
        cancelBatches()
    }

    @Query("UPDATE import_batch SET state = 'PREPARING' WHERE id IN (SELECT batchId FROM import_item WHERE status = 'FAILED' AND $RETRYABLE)")
    suspend fun reopenFailedBatches()

    @Query("UPDATE import_item SET status = 'PREPARING', attempts = 0, error = NULL WHERE status = 'FAILED' AND $RETRYABLE")
    suspend fun reopenFailedItems()

    @Transaction
    suspend fun retryFailed() {
        reopenFailedBatches()
        reopenFailedItems()
    }

    @Query("SELECT * FROM import_item WHERE status IN $SETTLED")
    suspend fun settledItems(): List<ImportItemEntity>

    @Query("SELECT stagedUri FROM import_item WHERE stagedUri IS NOT NULL AND status IN $NEEDED")
    suspend fun stagedInUse(): List<String>

    @Query(
        "SELECT import_item.* FROM import_item JOIN import_batch ON import_batch.id = import_item.batchId " +
            "WHERE import_batch.state IN ('DONE', 'CANCELLED')",
    )
    suspend fun finishedItems(): List<ImportItemEntity>

    @Query("DELETE FROM import_batch WHERE state IN ('DONE', 'CANCELLED')")
    suspend fun deleteFinishedBatches()

    @Query("SELECT COUNT(*) FROM screenshot WHERE uri = :uri")
    suspend fun screenshotsWithUri(uri: String): Int

    @Query("SELECT COUNT(*) FROM import_item WHERE sourceUri = :uri AND id != :exceptId AND status IN $NEEDED")
    suspend fun itemsNeeding(uri: String, exceptId: Long): Int

    @Query("SELECT COUNT(*) FROM import_item WHERE status IN $OPEN")
    suspend fun openCount(): Int

    /** Unfinished work that is able to run. Kept in the database, so it still holds after a restart. */
    @Query(
        "SELECT COUNT(*) FROM import_item JOIN import_batch ON import_batch.id = import_item.batchId " +
            "WHERE import_batch.state IN ('PREPARING', 'ACTIVE') AND import_item.status IN $OPEN",
    )
    suspend fun runningCount(): Int

    @Query(
        "SELECT COUNT(*) AS total, " +
            "COALESCE(SUM(import_item.status = 'IMPORTED'), 0) AS imported, " +
            "COALESCE(SUM(import_item.status = 'DUPLICATE'), 0) AS duplicates, " +
            "COALESCE(SUM(import_item.status = 'FAILED'), 0) AS failed, " +
            "COALESCE(SUM(import_item.status = 'FAILED' AND (import_item.error IS NULL OR " +
            "import_item.error NOT IN ('UNSUPPORTED_TYPE', 'CORRUPT'))), 0) AS retryable, " +
            "COALESCE(SUM(import_item.status = 'CANCELLED'), 0) AS cancelled, " +
            "COALESCE(SUM(import_item.status IN $OPEN), 0) AS open, " +
            "COALESCE(SUM(import_item.status = 'PROCESSING'), 0) AS processing, " +
            "COALESCE(SUM(import_batch.state = 'PREPARING' AND import_item.status = 'PREPARING'), 0) AS preparing, " +
            "COALESCE(SUM(import_batch.state = 'PAUSED' AND import_item.status IN $OPEN), 0) AS paused " +
            "FROM import_item JOIN import_batch ON import_batch.id = import_item.batchId",
    )
    fun observeCounts(): Flow<ImportCounts>

    @Query("SELECT displayName AS name, error FROM import_item WHERE status = 'FAILED' ORDER BY id LIMIT :limit")
    fun observeFailures(limit: Int): Flow<List<ImportFailure>>

    // Folders, kept in the source table that has existed since version 1.

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSource(source: SourceEntity): Long

    @Query("SELECT * FROM source WHERE treeUri = :treeUri")
    suspend fun sourceByUri(treeUri: String): SourceEntity?

    @Query("SELECT * FROM source WHERE id = :id")
    suspend fun source(id: Long): SourceEntity?

    @Query("SELECT * FROM source WHERE accessState != 'HIDDEN' ORDER BY id")
    fun observeSources(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM source WHERE accessState = 'HIDDEN'")
    suspend fun hiddenSources(): List<SourceEntity>

    @Query("UPDATE source SET accessState = :state WHERE id = :id")
    suspend fun setSourceState(id: Long, state: String)

    @Query("DELETE FROM source WHERE id = :id")
    suspend fun deleteSource(id: Long)

    /** Records and queued items that open their file through a folder's permission. substr, as URIs contain '%'. */
    @Query(
        "SELECT (SELECT COUNT(*) FROM screenshot WHERE substr(uri, 1, length(:prefix)) = :prefix) + " +
            "(SELECT COUNT(*) FROM import_item WHERE substr(sourceUri, 1, length(:prefix)) = :prefix AND status IN $NEEDED)",
    )
    suspend fun usesUnder(prefix: String): Int
}

data class ImportCounts(
    val total: Int,
    val imported: Int,
    val duplicates: Int,
    val failed: Int,
    val cancelled: Int,
    val open: Int,
    val processing: Int,
    val preparing: Int,
    val paused: Int,
    val retryable: Int,
)

data class ImportFailure(val name: String?, val error: String?)
