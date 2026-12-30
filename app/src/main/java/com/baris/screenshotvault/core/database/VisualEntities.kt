package com.baris.screenshotvault.core.database

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.PrimaryKey

/**
 * Where visual analysis of one image stands. Derived from the image, so it is not part of a backup.
 * [state] is PENDING, PROCESSING, DONE, FAILED or DEFERRED (out of reach for now). PENDING and FAILED are tried again
 * while [attempts] allows, DEFERRED once by the first analysis after the app starts and whenever the user asks.
 */
@Entity(
    tableName = "visual_analysis",
    foreignKeys = [
        ForeignKey(entity = ScreenshotEntity::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class VisualAnalysisEntity(
    @PrimaryKey val screenshotId: Long,
    val version: Int,
    val attempts: Int,
    val state: String,
    val subcategoryId: Long?,
    val confidence: Float?,
    /** Everything the model saw, as [com.baris.screenshotvault.core.vision.StoredLabels] writes it. */
    val labels: String? = null,
)

data class VisualResult(val subcategoryId: Long?, val confidence: Float?, val labels: String? = null)

data class VisualCounts(val total: Int, val done: Int, val failed: Int)

/** What search needs to know about one image besides its text. */
data class SearchMeta(
    val id: Long,
    val categoryId: Long?,
    val subcategoryId: Long?,
    val categoryIsManual: Boolean,
    val contentFormat: com.baris.screenshotvault.domain.model.ContentFormat,
    val dateAdded: Long,
    /** Built-in tag keys on the image, separated by spaces. */
    val tagKeys: String?,
    /** Names of the user's own tags, one per line. */
    val tagNames: String?,
    /** Those of [tagKeys] that the user decided on. */
    val ownTagKeys: String? = null,
    /** What the image model saw, see [com.baris.screenshotvault.core.vision.StoredLabels]. */
    val labels: String? = null,
    val dateModified: Long = 0,
    val fileSize: Long = 0,
    val isFavorite: Boolean = false,
    /** From the document the text was read as, if any. */
    val docType: String? = null,
    val docDay: Long? = null,
    val merchant: String? = null,
)
