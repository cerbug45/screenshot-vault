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
)

enum class SortOrder { NEWEST, OLDEST }

enum class ImportError { INACCESSIBLE, UNSUPPORTED_TYPE, CORRUPT, NO_SPACE, UNKNOWN }

sealed interface ImportResult {
    data object Imported : ImportResult
    data object Duplicate : ImportResult
    data class Failed(val error: ImportError, val name: String?) : ImportResult
}
