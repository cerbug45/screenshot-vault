package com.baris.screenshotvault.data.importing

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.baris.screenshotvault.data.image.GRANT_LIMIT
import com.baris.screenshotvault.data.image.SUPPORTED_TYPES
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Reads folders picked with the system's folder picker. Needs no storage permission. */
class FolderScanner @Inject constructor(@ApplicationContext private val context: Context) : FolderAccess {
    private val resolver get() = context.contentResolver

    override fun hasAccess(treeUri: String) =
        resolver.persistedUriPermissions.any { it.isReadPermission && it.uri.toString() == treeUri }

    override fun takeAccess(treeUri: String): Boolean {
        if (hasAccess(treeUri)) return true
        // One more would push out the oldest grant, which an imported image may depend on.
        if (resolver.persistedUriPermissions.size >= GRANT_LIMIT) return false
        return try {
            // Writing is only used to delete a file the user has chosen to delete. Some providers only let us read.
            try {
                resolver.takePersistableUriPermission(Uri.parse(treeUri), READ_AND_WRITE)
            } catch (_: SecurityException) {
                resolver.takePersistableUriPermission(Uri.parse(treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            true
        } catch (_: SecurityException) {
            false
        }
    }

    override fun releaseAccess(treeUri: String) {
        try {
            resolver.releasePersistableUriPermission(Uri.parse(treeUri), READ_AND_WRITE)
        } catch (_: SecurityException) {
            // There was no grant to release.
        }
    }

    override suspend fun name(treeUri: String): String = withContext(Dispatchers.IO) {
        val tree = Uri.parse(treeUri)
        val fromProvider = try {
            val root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            resolver.query(root, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
        // Without access the name still comes from the address.
        fromProvider ?: tree.lastPathSegment.orEmpty().substringAfterLast(':').substringAfterLast('/')
    }

    override suspend fun images(treeUri: String, includeSubfolders: Boolean): List<FolderImage> =
        withContext(Dispatchers.IO) {
            val tree = Uri.parse(treeUri)
            val columns = arrayOf(
                Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED,
            )
            val found = mutableListOf<FolderImage>()
            val root = DocumentsContract.getTreeDocumentId(tree)
            // Picking a preview folder itself brings in nothing either.
            val pending = ArrayDeque(if (isPreviewFolder(documentPath(root))) emptyList() else listOf(root))
            val seen = mutableSetOf<String>()
            while (pending.isNotEmpty()) {
                coroutineContext.ensureActive()
                val folder = pending.removeFirst()
                if (!seen.add(folder)) continue
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder)
                val cursor = resolver.query(children, columns, null, null, null) ?: throw IOException("unreadable folder")
                cursor.use {
                    while (it.moveToNext()) {
                        val id = it.getString(0) ?: continue
                        val type = it.getString(2)
                        if (type == Document.MIME_TYPE_DIR) {
                            // The name is checked too, for providers whose ids are not paths.
                            val preview = isPreviewFolder(documentPath(id)) || isPreviewFolder(it.getString(1).orEmpty())
                            if (includeSubfolders && !preview) pending.add(id)
                        } else if (type?.lowercase() in SUPPORTED_TYPES) {
                            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString()
                            found += FolderImage(uri, it.getString(1) ?: "image", it.getLong(3))
                        }
                    }
                }
            }
            found.sortedByDescending { it.modified }
        }
}

private const val READ_AND_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
