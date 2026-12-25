package com.baris.screenshotvault.data.image

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import android.webkit.MimeTypeMap
import com.baris.screenshotvault.core.database.STORAGE_COPY
import com.baris.screenshotvault.core.database.STORAGE_REFERENCE
import com.baris.screenshotvault.domain.model.ImportError
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private val SUPPORTED_TYPES = setOf(
    "image/png", "image/jpeg", "image/webp", "image/gif", "image/bmp", "image/x-ms-bmp",
    "image/heic", "image/heif", "image/avif",
)

class AndroidImageStore @Inject constructor(@ApplicationContext private val context: Context) : ImageStore {
    private val resolver get() = context.contentResolver
    private val importDir get() = File(context.filesDir, "imports")

    // Android 10 and older keep 128 grants, newer versions 512. Past the limit the system silently drops the
    // oldest one, which would break an earlier import, so a copy is made instead.
    private val grantLimit = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) 512 else 128

    override suspend fun inspect(uri: String): ImageInfo = withContext(Dispatchers.IO) {
        val source = Uri.parse(uri)
        var name: String? = null
        try {
            var size = -1L
            var modified = 0L
            if (source.scheme == "file") {
                val file = File(source.path.orEmpty())
                name = file.name
                modified = file.lastModified()
            } else {
                resolver.query(source, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        fun column(key: String) =
                            cursor.getColumnIndex(key).takeIf { it >= 0 && !cursor.isNull(it) }
                        column(OpenableColumns.DISPLAY_NAME)?.let { name = cursor.getString(it) }
                        column(OpenableColumns.SIZE)?.let { size = cursor.getLong(it) }
                        // Documents report milliseconds, MediaStore reports seconds.
                        modified = column("last_modified")?.let { cursor.getLong(it) }
                            ?: column("date_modified")?.let { cursor.getLong(it) * 1000 } ?: 0L
                    }
                }
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open(source).use { BitmapFactory.decodeStream(it, null, bounds) }

            val mime = (resolver.getType(source) ?: bounds.outMimeType ?: mimeFromName(name))?.lowercase()
            if (mime == null || mime !in SUPPORTED_TYPES) throw ImageStoreException(ImportError.UNSUPPORTED_TYPE, name)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw ImageStoreException(ImportError.CORRUPT, name)

            val digest = MessageDigest.getInstance("SHA-256")
            var read = 0L
            open(source).use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                    read += count
                }
            }
            ImageInfo(
                displayName = name?.takeIf { it.isNotBlank() } ?: source.lastPathSegment ?: "image",
                mimeType = mime,
                fileSize = if (size > 0) size else read,
                width = bounds.outWidth,
                height = bounds.outHeight,
                dateModified = modified,
                contentHash = digest.digest().joinToString("") { "%02x".format(it) },
            )
        } catch (e: SecurityException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, name, e)
        } catch (e: IOException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, name, e)
        } catch (e: IllegalArgumentException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, name, e)
        }
    }

    private fun open(uri: Uri): InputStream = resolver.openInputStream(uri) ?: throw FileNotFoundException()

    private fun mimeFromName(name: String?): String? =
        name?.substringAfterLast('.', "")?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.lowercase()) }

    override suspend fun keep(uri: String, info: ImageInfo): StoredImage = withContext(Dispatchers.IO) {
        if (persistGrant(Uri.parse(uri))) StoredImage(uri, STORAGE_REFERENCE) else copy(Uri.parse(uri), info)
    }

    private fun persistGrant(uri: Uri): Boolean {
        if (uri.scheme != "content") return false
        if (hasGrant(uri)) return true
        if (resolver.persistedUriPermissions.size >= grantLimit) return false
        return try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun hasGrant(uri: Uri) = resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }

    /** Written under a temporary name and renamed, so a half-written file is never referenced. */
    private suspend fun copy(source: Uri, info: ImageInfo): StoredImage {
        val directory = importDir.apply { mkdirs() }
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(info.mimeType) ?: "img"
        val target = File(directory, "${UUID.randomUUID()}.$extension")
        val temporary = File(directory, "${target.name}.tmp")
        try {
            open(source).use { input ->
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            }
            if (!temporary.renameTo(target)) throw IOException("rename failed")
        } catch (e: IOException) {
            val full = (e.cause as? ErrnoException)?.errno == OsConstants.ENOSPC || directory.usableSpace < info.fileSize
            throw ImageStoreException(if (full) ImportError.NO_SPACE else ImportError.INACCESSIBLE, info.displayName, e)
        } catch (e: SecurityException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, info.displayName, e)
        } finally {
            temporary.delete()
        }
        return StoredImage(Uri.fromFile(target).toString(), STORAGE_COPY)
    }

    override suspend fun isDurable(uri: String, storageType: String): Boolean = withContext(Dispatchers.IO) {
        val source = Uri.parse(uri)
        if (storageType == STORAGE_COPY) return@withContext ownedFile(source)?.isFile == true
        if (!hasGrant(source)) return@withContext false
        try {
            open(source).close()
            true
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun discard(uri: String, storageType: String) = withContext(Dispatchers.IO) {
        val source = Uri.parse(uri)
        if (storageType == STORAGE_COPY) {
            ownedFile(source)?.delete()
        } else {
            try {
                resolver.releasePersistableUriPermission(source, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // There was no grant to release.
            }
        }
        Unit
    }

    /** Only files directly inside the import folder can ever be deleted. */
    private fun ownedFile(uri: Uri): File? {
        if (uri.scheme != "file") return null
        val file = File(uri.path ?: return null).canonicalFile
        return file.takeIf { it.parentFile == importDir.canonicalFile }
    }

    override suspend fun removeOrphans(knownUris: Set<String>): Unit = withContext(Dispatchers.IO) {
        val knownFiles = knownUris.mapNotNull { ownedFile(Uri.parse(it))?.name }.toSet()
        importDir.listFiles()?.filter { it.name !in knownFiles }?.forEach { it.delete() }
    }
}
