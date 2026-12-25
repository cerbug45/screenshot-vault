package com.baris.screenshotvault.core.database

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "source",
    indices = [Index(value = ["treeUri"], unique = true)],
)
data class SourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val treeUri: String,
    val type: String,
    val lastScannedAt: Long?,
    val accessState: String,
)

@Entity(tableName = "category", indices = [Index(value = ["key"], unique = true)])
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val customName: String?,
    val color: Int,
    val isCustom: Boolean,
)

@Entity(
    tableName = "screenshot",
    foreignKeys = [
        ForeignKey(entity = SourceEntity::class, parentColumns = ["id"], childColumns = ["sourceId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [
        Index(value = ["uri"], unique = true),
        Index("sourceId"), Index("categoryId"), Index("contentHash"),
        Index("dateAdded"), Index("dateModified"), Index("isFavorite"), Index("ocrStatus"),
    ],
)
data class ScreenshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val sourceId: Long?,
    val displayName: String,
    val mimeType: String,
    val fileSize: Long,
    val width: Int,
    val height: Int,
    val dateAdded: Long,
    val dateModified: Long,
    val indexedAt: Long?,
    val extractedText: String,
    val categoryId: Long?,
    val categoryIsManual: Boolean,
    val isFavorite: Boolean,
    val ocrStatus: String,
    val ocrError: String?,
    val contentHash: String?,
    /** [STORAGE_REFERENCE]: [uri] is the user's own file. [STORAGE_COPY]: [uri] is a file this app owns. */
    @ColumnInfo(defaultValue = STORAGE_REFERENCE) val storageType: String = STORAGE_REFERENCE,
)

const val STORAGE_REFERENCE = "REFERENCE"
const val STORAGE_COPY = "COPY"

@Entity(tableName = "search_history", indices = [Index(value = ["query"], unique = true)])
data class SearchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val query: String,
    val searchedAt: Long,
)
