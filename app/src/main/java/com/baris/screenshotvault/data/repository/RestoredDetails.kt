package com.baris.screenshotvault.data.repository

import com.baris.screenshotvault.domain.model.Category

/** [text] is null when the image had not been read yet. */
data class RestoredDetails(
    val displayName: String,
    val dateAdded: Long,
    val dateModified: Long,
    val favorite: Boolean,
    val manualCategory: Category?,
    val text: String?,
)
