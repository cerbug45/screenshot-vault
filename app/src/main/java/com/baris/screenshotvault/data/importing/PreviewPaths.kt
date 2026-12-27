package com.baris.screenshotvault.data.importing

import java.net.URLDecoder

/** Folders where the system and gallery apps keep small previews. Other hidden folders hold real pictures. */
private val PREVIEW_FOLDERS = setOf(".thumbnails", ".thumbnail", ".thumbs", ".thumbcache", ".cache")

/** True if [path], a folder as "DCIM/.thumbnails", is or lies inside a preview or cache folder. */
internal fun isPreviewFolder(path: String): Boolean {
    val parts = path.split('/').filter { it.isNotEmpty() }.map { it.lowercase() }
    if (parts.any { it in PREVIEW_FOLDERS }) return true
    // Android/data/<package>/cache and its siblings. A folder simply called "cache" may be the user's own.
    return parts.indices.any {
        parts[it] == "android" && parts.getOrNull(it + 1) in setOf("data", "media") && parts.getOrNull(it + 3) == "cache"
    }
}

/** The path inside a document id such as "primary:DCIM/a.jpg". Other providers' ids may not be paths at all. */
internal fun documentPath(documentId: String) = documentId.substringAfter(':')

/** True if the address itself shows that the file lies in a preview folder. */
internal fun isPreviewUri(uri: String): Boolean {
    if (!uri.startsWith("content://")) return false
    val encoded = uri.substringAfter("/document/", "")
    if (encoded.isEmpty()) return false
    val id = try {
        URLDecoder.decode(encoded.replace("+", "%2B"), "UTF-8")
    } catch (_: IllegalArgumentException) {
        return false
    }
    return isPreviewFolder(documentPath(id).substringBeforeLast('/', ""))
}
