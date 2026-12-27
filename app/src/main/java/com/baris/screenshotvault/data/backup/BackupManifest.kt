package com.baris.screenshotvault.data.backup

import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.core.database.TagOnImage
import com.baris.screenshotvault.data.repository.RestoredDetails
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.domain.model.TagKind
import com.baris.screenshotvault.domain.model.TagSource
import org.json.JSONArray
import org.json.JSONObject

/*
 * The manifest entry of one image. Versions 2 and 3 are only read. Since version 3, keys are stored and not ids. Version 4
 * has the same entry and adds what [Extras] and the vault hold, see ExtrasJson.kt.
 * A new field needs a new version: an older app would drop it without saying so.
 */

internal const val BACKUP_V2 = 2
internal const val BACKUP_V3 = 3
internal const val BACKUP_V4 = 4

/** Throws UNSUPPORTED for a value that has no key, so that it is never left out silently. */
internal fun manifestItem(
    id: String,
    row: ScreenshotEntity,
    hasText: Boolean,
    tags: List<TagOnImage>,
    albumUri: String?,
): JSONObject {
    val category = row.categoryId?.let { CatalogCategory.fromId(it) ?: unsupported() }
    val subcategory = row.subcategoryId?.let { Subcategory.fromId(it) ?: unsupported() }
    if (subcategory != null && subcategory.category != category) unsupported()
    // A null value leaves the field out.
    return JSONObject()
        .put("id", id)
        .put("name", row.displayName)
        .put("mime", row.mimeType)
        .put("added", row.dateAdded)
        .put("modified", row.dateModified)
        .put("favorite", row.isFavorite)
        .put("hasText", hasText)
        .put("category", category?.key)
        .put("categoryManual", row.categoryIsManual)
        .put("subcategory", subcategory?.key)
        .put("format", row.contentFormat.key)
        .put("confidence", row.categoryConfidence?.toDouble())
        .put("classifier", row.classifierVersion)
        .put("album", albumUri)
        .put("tags", JSONArray().also { array -> tags.forEach { array.put(it.toJson()) } })
}

private fun TagOnImage.toJson() = JSONObject()
    .put("key", key)
    .put("name", customName)
    .put("kind", kind.name)
    .put("source", source.name)
    .put("confidence", confidence?.toDouble())
    .put("removed", isRemoved)

/** The text is in its own entry and is added by the caller. */
internal fun readItem(item: JSONObject, version: Int): RestoredDetails {
    val saved = RestoredDetails(
        displayName = item.getString("name"),
        dateAdded = item.getLong("added"),
        dateModified = item.getLong("modified"),
        favorite = item.getBoolean("favorite"),
        category = null,
        categoryIsManual = false,
        text = null,
    )
    if (version == BACKUP_V2) {
        // Version 2 holds the id of a category the user chose, or 0.
        val chosen = CatalogCategory.fromId(item.getLong("category"))
        return saved.copy(category = chosen, categoryIsManual = chosen != null)
    }
    val category = item.optional("category")?.let { CatalogCategory.fromKey(it) ?: unsupported() }
    val subcategory = item.optional("subcategory")?.let { Subcategory.fromKey(it) ?: unsupported() }
    if (subcategory != null && subcategory.category != category) invalid()
    val format = item.getString("format").let { key -> ContentFormat.entries.firstOrNull { it.key == key } ?: unsupported() }
    val tags = item.getJSONArray("tags")
    return saved.copy(
        category = category,
        categoryIsManual = item.getBoolean("categoryManual"),
        subcategory = subcategory,
        format = format,
        confidence = item.confidence(),
        classifierVersion = item.getInt("classifier"),
        albumUri = item.optional("album"),
        tags = (0 until tags.length()).map { readTag(tags.getJSONObject(it)) },
    )
}

private fun readTag(tag: JSONObject): TagOnImage {
    val key = tag.optional("key")
    val name = tag.optional("name")
    if ((key == null) == (name == null)) invalid()
    val kind = tag.getString("kind")
    val source = tag.getString("source")
    return TagOnImage(
        key = key,
        customName = name,
        kind = TagKind.entries.firstOrNull { it.name == kind } ?: unsupported(),
        source = TagSource.entries.firstOrNull { it.name == source } ?: unsupported(),
        confidence = tag.confidence(),
        isRemoved = tag.getBoolean("removed"),
    )
}

private fun JSONObject.optional(name: String): String? = if (has(name)) getString(name) else null

private fun JSONObject.confidence(): Float? = if (has("confidence")) getDouble("confidence").toFloat() else null

internal fun unsupported(): Nothing = throw BackupException(BackupError.UNSUPPORTED)

internal fun invalid(): Nothing = throw BackupException(BackupError.INVALID)
