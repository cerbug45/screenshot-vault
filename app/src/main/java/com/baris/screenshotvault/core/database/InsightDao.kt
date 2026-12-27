package com.baris.screenshotvault.core.database

import androidx.room3.Dao
import androidx.room3.Query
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
}
