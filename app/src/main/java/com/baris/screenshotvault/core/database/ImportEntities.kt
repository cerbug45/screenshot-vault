package com.baris.screenshotvault.core.database

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/** Batch states: PREPARING, ACTIVE, PAUSED (no storage space), CANCELLED, DONE. */
@Entity(
    tableName = "import_batch",
    foreignKeys = [
        ForeignKey(entity = SourceEntity::class, parentColumns = ["id"], childColumns = ["sourceId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("sourceId"), Index("state")],
)
data class ImportBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: Long?,
    val createdAt: Long,
    val state: String,
    /** Only reconnect records that already exist; never add new ones. */
    val repairOnly: Boolean,
)

/** Item states: PREPARING, PENDING, PROCESSING, IMPORTED, DUPLICATE, FAILED, CANCELLED. */
@Entity(
    tableName = "import_item",
    foreignKeys = [
        ForeignKey(entity = ImportBatchEntity::class, parentColumns = ["id"], childColumns = ["batchId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("batchId"), Index("status"), Index("sourceUri")],
)
data class ImportItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: Long,
    val sourceUri: String,
    val displayName: String?,
    /** A private copy, made when the system would not grant lasting access to [sourceUri]. */
    val stagedUri: String?,
    val status: String,
    val error: String?,
    val attempts: Int,
)
