package com.baris.screenshotvault.domain.model

data class Screenshot(
    val id: Long,
    val uri: String,
    val displayName: String,
    val mimeType: String,
    val fileSize: Long,
    val width: Int,
    val height: Int,
    val dateAdded: Long,
    val dateModified: Long,
    val isFavorite: Boolean,
    val ocrStatus: OcrStatus = OcrStatus.PENDING,
    val ocrError: OcrError? = null,
    /** Exactly as recognised. Only loaded for the detail screen and search results. */
    val text: String = "",
    /** Null until the text has been read, unless the user chose one. */
    val category: CatalogCategory? = null,
    val categoryIsManual: Boolean = false,
    val subcategory: Subcategory? = null,
    val format: ContentFormat = ContentFormat.UNKNOWN,
    /** How sure the automatic category is, from 0 to 1. */
    val confidence: Float? = null,
)

enum class OcrStatus { PENDING, PROCESSING, COMPLETED, FAILED }

enum class OcrError { INACCESSIBLE, UNREADABLE, UNKNOWN }

data class OcrProgress(val total: Int, val completed: Int, val failed: Int) {
    val waiting: Int get() = total - completed - failed
}

enum class SortOrder { NEWEST, OLDEST }

enum class ImportError { INACCESSIBLE, UNSUPPORTED_TYPE, CORRUPT, NO_SPACE, NEEDS_RESELECT, UNKNOWN;

    /** Trying the same file again cannot help. */
    val permanent: Boolean get() = this == UNSUPPORTED_TYPE || this == CORRUPT
}

sealed interface ImportResult {
    data object Imported : ImportResult
    data object Duplicate : ImportResult

    /** A reconnect found no record for this file. */
    data object Skipped : ImportResult

    /** Cancelled before anything was written. */
    data object Cancelled : ImportResult
    data class Failed(val error: ImportError, val name: String?) : ImportResult
}
