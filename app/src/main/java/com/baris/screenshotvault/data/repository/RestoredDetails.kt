package com.baris.screenshotvault.data.repository

import com.baris.screenshotvault.core.database.TagOnImage
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory

/** What a backup says about one image. [text] is null when the image had not been read yet. */
data class RestoredDetails(
    val displayName: String,
    val dateAdded: Long,
    val dateModified: Long,
    val favorite: Boolean,
    val category: CatalogCategory?,
    val categoryIsManual: Boolean,
    val text: String?,
    val subcategory: Subcategory? = null,
    val format: ContentFormat = ContentFormat.UNKNOWN,
    val confidence: Float? = null,
    val classifierVersion: Int = 0,
    val tags: List<TagOnImage> = emptyList(),
    /** The picked folder the image came from. */
    val albumUri: String? = null,
)

/**
 * One image of a backup. [extract] writes it to a temporary file and returns its URI, [release] removes that file,
 * and [text] reads the recognised text only when it is about to be written.
 */
class RestoreEntry(
    val details: RestoredDetails,
    val extract: () -> String,
    val release: () -> Unit,
    val text: () -> String?,
)

/** [skipped] images could not be read on this device. [albumsUnmatched] records are not linked to their folder. */
data class RestoreReport(val restored: Int, val existing: Int, val skipped: Int, val albumsUnmatched: Int)
