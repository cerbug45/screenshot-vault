package com.baris.screenshotvault.data.image

import android.provider.DocumentsContract
import com.baris.screenshotvault.core.vision.Pixels
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.exifinterface.media.ExifInterface
import kotlin.coroutines.cancellation.CancellationException
import com.baris.screenshotvault.core.database.STORAGE_COPY
import com.baris.screenshotvault.core.database.STORAGE_REFERENCE
import com.baris.screenshotvault.data.backup.isDiskFull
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

internal val SUPPORTED_TYPES = setOf(
    "image/png", "image/jpeg", "image/webp", "image/gif", "image/bmp", "image/x-ms-bmp",
    "image/heic", "image/heif", "image/avif",
)

/** What the content shows counts for more than what a provider or the file name claims. */
internal fun imageType(decoded: String?, declared: String?, fromName: String?): String? =
    (decoded ?: declared ?: fromName)?.lowercase()?.let { if (it == "image/jpg") "image/jpeg" else it }

/** Older Android versions cannot open some formats at all; such a file is not damaged. */
internal fun canDecode(type: String, sdk: Int): Boolean = when (type) {
    "image/heic", "image/heif" -> sdk >= 28
    "image/avif" -> sdk >= 31
    else -> true
}

// Android 10 and older keep 128 grants, newer versions 512. Past the limit the system silently drops the oldest
// one, which would break an earlier import.
internal val GRANT_LIMIT get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) 512 else 128

private const val TILE_SIDE = 2048
private const val TILE_OVERLAP = 256
private val REGION_TYPES = setOf("image/png", "image/jpeg", "image/webp")

class AndroidImageStore @Inject constructor(@ApplicationContext private val context: Context) : ImageStore {
    private val resolver get() = context.contentResolver
    private val importDir get() = File(context.filesDir, "imports")

    private val stagingDir get() = File(context.filesDir, "import-staging")

    override suspend fun inspect(uri: String): ImageInfo = withContext(Dispatchers.IO) {
        val source = Uri.parse(uri)
        var name: String? = null
        try {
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
                        // Documents report milliseconds, MediaStore reports seconds.
                        modified = column("last_modified")?.let { cursor.getLong(it) }
                            ?: column("date_modified")?.let { cursor.getLong(it) * 1000 } ?: 0L
                    }
                }
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open(source).use { BitmapFactory.decodeStream(it, null, bounds) }

            val mime = imageType(bounds.outMimeType, resolver.getType(source), mimeFromName(name))
            if (mime == null || mime !in SUPPORTED_TYPES || (bounds.outWidth <= 0 && !canDecode(mime, Build.VERSION.SDK_INT))) throw ImageStoreException(ImportError.UNSUPPORTED_TYPE, name)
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
                // What was actually read, not what a provider claims about the file.
                fileSize = read,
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

    override suspend fun hasCameraExif(uri: String): Boolean = withContext(Dispatchers.IO) {
        val source = Uri.parse(uri)
        try {
            val exif = open(source).use { ExifInterface(it) }
            fun has(tag: String) = !exif.getAttribute(tag).isNullOrBlank()
            (has(ExifInterface.TAG_MAKE) || has(ExifInterface.TAG_MODEL)) &&
                (has(ExifInterface.TAG_F_NUMBER) || has(ExifInterface.TAG_EXPOSURE_TIME) ||
                    has(ExifInterface.TAG_FOCAL_LENGTH))
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            // The grant is gone. Only picking the file again brings it back, and that queues a new analysis.
            false
        } catch (e: FileNotFoundException) {
            // A missing copy of our own stays missing. Another provider's file may only be away for a while.
            if (ownedFile(source)?.exists() == false) false else throw ImageStoreException(ImportError.INACCESSIBLE, cause = e)
        } catch (e: Exception) {
            throw ImageStoreException(ImportError.INACCESSIBLE, cause = e)
        }
    }

    override suspend fun forEachTile(uri: String, detail: Detail, action: suspend (ImageTile) -> Unit) = withContext(Dispatchers.IO) {
        val source = Uri.parse(uri)
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open(source).use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw ImageStoreException(ImportError.CORRUPT)
            val orientation = open(source).use { ExifInterface(it) }
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            val upright = orientation == ExifInterface.ORIENTATION_NORMAL ||
                orientation == ExifInterface.ORIENTATION_UNDEFINED
            // Scrolling screenshots: shrinking them to fit would make the letters unreadable, so cut them up instead.
            val tall = upright && bounds.outHeight > bounds.outWidth * 2L &&
                bounds.outWidth.toLong() * bounds.outHeight > Detail.TEXT.pixels &&
                bounds.outMimeType in REGION_TYPES
            if (tall) decodeTiles(source, bounds.outWidth, bounds.outHeight, detail, action)
            else decodeWhole(source, bounds.outWidth, bounds.outHeight, orientation, detail, action)
        } catch (e: SecurityException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, cause = e)
        } catch (e: IOException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, cause = e)
        }
    }

    private suspend fun decodeWhole(
        source: Uri,
        width: Int,
        height: Int,
        orientation: Int,
        detail: Detail,
        action: suspend (ImageTile) -> Unit,
    ) {
        var sample = 1
        while ((width / sample).toLong() * (height / sample) > detail.pixels) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = open(source).use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw ImageStoreException(ImportError.CORRUPT)
        val matrix = orientationMatrix(orientation)
        val bitmap = if (matrix.isIdentity) {
            decoded
        } else {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                .also { if (it !== decoded) decoded.recycle() }
        }
        try {
            action(ImageTile(bitmap, 0, bitmap.height))
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun decodeTiles(source: Uri, width: Int, height: Int, detail: Detail, action: suspend (ImageTile) -> Unit) {
        var fit = 1
        while (width / fit > TILE_SIDE) fit *= 2
        // The same parts of the image, however small they are decoded.
        val tileHeight = TILE_SIDE * fit
        val overlap = TILE_OVERLAP * fit
        var sample = fit
        while ((width / sample).toLong() * (tileHeight / sample) > detail.pixels) sample *= 2
        val margin = overlap / sample / 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        open(source).use { input ->
            @Suppress("DEPRECATION") // The replacement needs API 31.
            val decoder = BitmapRegionDecoder.newInstance(input, false) ?: throw ImageStoreException(ImportError.CORRUPT)
            try {
                var top = 0
                while (true) {
                    coroutineContext.ensureActive()
                    val bottom = minOf(top + tileHeight, height)
                    val bitmap = decoder.decodeRegion(Rect(0, top, width, bottom), options)
                        ?: throw ImageStoreException(ImportError.CORRUPT)
                    val last = bottom == height
                    try {
                        val keepFrom = if (top == 0) 0 else margin
                        val keepUntil = if (last) Int.MAX_VALUE else bitmap.height - margin
                        action(ImageTile(bitmap, keepFrom, keepUntil, last))
                    } finally {
                        bitmap.recycle()
                    }
                    if (last) break
                    top = bottom - overlap
                }
            } finally {
                decoder.recycle()
            }
        }
    }

    override suspend fun picture(uri: String, pixels: Long): Bitmap = withContext(Dispatchers.IO) {
        val source = Uri.parse(uri)
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open(source).use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw ImageStoreException(ImportError.CORRUPT)
            val orientation = open(source).use { ExifInterface(it) }
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            val size = bounds.outWidth.toLong() * bounds.outHeight
            // Halved as often as leaves enough, and then brought to size: half as wide as needed would be hard to read.
            var sample = 1
            while (size / (sample * 2L * sample * 2L) >= pixels) sample *= 2
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = true
            }
            val decoded = open(source).use { BitmapFactory.decodeStream(it, null, options) } ?: throw ImageStoreException(ImportError.CORRUPT)
            val matrix = orientationMatrix(orientation)
            val scale = kotlin.math.sqrt(pixels.toDouble() / (decoded.width.toLong() * decoded.height)).toFloat()
            if (scale < 1f) matrix.postScale(scale, scale)
            if (matrix.isIdentity) return@withContext decoded
            val turned = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (turned !== decoded) decoded.recycle()
            if (turned.isMutable) turned else turned.copy(Bitmap.Config.ARGB_8888, true).also { turned.recycle() }
        } catch (e: SecurityException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, cause = e)
        } catch (e: IOException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, cause = e)
        }
    }

    override suspend fun read(uri: String, action: (InputStream) -> Unit) = withContext(Dispatchers.IO) {
        try {
            open(Uri.parse(uri)).use(action)
        } catch (e: SecurityException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, cause = e)
        } catch (e: IOException) {
            throw ImageStoreException(if (e.isDiskFull()) ImportError.NO_SPACE else ImportError.INACCESSIBLE, cause = e)
        }
    }

    override suspend fun preview(uri: String): Pixels? = withContext(Dispatchers.IO) {
        val source = Uri.parse(uri)
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open(source).use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
            var sample = 1
            // Twice the size it ends up with, so that the last step still averages.
            while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= PREVIEW_SIDE * 4) sample *= 2
            val decoded = open(source).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                ?: return@withContext null
            val matrix = orientationMatrix(
                open(source).use { ExifInterface(it) }.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL),
            )
            val upright = if (matrix.isIdentity) decoded else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            val pixels = upright.toPreview()
            if (upright !== decoded) upright.recycle()
            decoded.recycle()
            pixels
        } catch (e: SecurityException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, cause = e)
        } catch (e: IOException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, cause = e)
        }
    }

    private fun hasWriteGrant(uri: Uri) = uri.scheme == "content" && resolver.persistedUriPermissions.any {
        it.isWritePermission && uri.toString().startsWith("${it.uri}/document/")
    }

    override suspend fun canDeleteOriginal(uri: String): Boolean = hasWriteGrant(Uri.parse(uri))

    override suspend fun deleteOriginal(uri: String): Boolean = withContext(Dispatchers.IO) {
        val source = Uri.parse(uri)
        if (!hasWriteGrant(source)) return@withContext false
        try {
            DocumentsContract.deleteDocument(resolver, source)
        } catch (_: Exception) {
            // The provider may refuse, or the file is already gone.
            false
        }
    }

    private fun orientationMatrix(orientation: Int) = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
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
        if (resolver.persistedUriPermissions.size >= GRANT_LIMIT) return false
        return try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /** A grant for the file itself, or for a folder it was listed from. */
    private fun hasGrant(uri: Uri) = resolver.persistedUriPermissions.any {
        it.isReadPermission && (it.uri == uri || uri.toString().startsWith("${it.uri}/document/"))
    }

    /** Written under a temporary name and renamed, so a half-written file is never referenced. */
    private suspend fun copy(source: Uri, info: ImageInfo): StoredImage {
        val directory = importDir.apply { mkdirs() }
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(info.mimeType) ?: "img"
        val target = File(directory, "${UUID.randomUUID()}.$extension")
        val temporary = File(directory, "${target.name}.tmp")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            open(source).use { input ->
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                }
            }
            // A source that ended early or changed since it was inspected must not be recorded as imported.
            if (digest.digest().joinToString("") { "%02x".format(it) } != info.contentHash) throw IOException("incomplete copy")
            if (!temporary.renameTo(target)) throw IOException("rename failed")
        } catch (e: IOException) {
            val full = e.isDiskFull()
            throw ImageStoreException(if (full) ImportError.NO_SPACE else ImportError.INACCESSIBLE, info.displayName, e)
        } catch (e: SecurityException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, info.displayName, e)
        } finally {
            temporary.delete()
        }
        return StoredImage(Uri.fromFile(target).toString(), STORAGE_COPY)
    }

    override suspend fun prepare(uri: String): Prepared = withContext(Dispatchers.IO) {
        val source = Uri.parse(uri)
        var name: String? = null
        var size = -1L
        try {
            if (source.scheme == "file") {
                name = File(source.path.orEmpty()).name
            } else {
                resolver.query(source, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        fun column(key: String) = cursor.getColumnIndex(key).takeIf { it >= 0 && !cursor.isNull(it) }
                        column(OpenableColumns.DISPLAY_NAME)?.let { name = cursor.getString(it) }
                        column(OpenableColumns.SIZE)?.let { size = cursor.getLong(it) }
                    }
                }
            }
            if (persistGrant(source)) Prepared(null, name) else Prepared(stage(source, size), name)
        } catch (e: SecurityException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, name, e)
        } catch (e: IOException) {
            val full = e.isDiskFull()
            throw ImageStoreException(if (full) ImportError.NO_SPACE else ImportError.INACCESSIBLE, name, e)
        } catch (e: IllegalArgumentException) {
            throw ImageStoreException(ImportError.INACCESSIBLE, name, e)
        }
    }

    /** Written under a temporary name and renamed, like [copy]. */
    private suspend fun stage(source: Uri, expectedSize: Long): String {
        val directory = stagingDir.apply { mkdirs() }
        val target = File(directory, UUID.randomUUID().toString())
        val temporary = File(directory, "${target.name}.tmp")
        try {
            var written = 0L
            open(source).use { input ->
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        written += count
                    }
                }
            }
            if (expectedSize > 0 && written != expectedSize) throw IOException("incomplete copy")
            if (!temporary.renameTo(target)) throw IOException("rename failed")
        } finally {
            temporary.delete()
        }
        return Uri.fromFile(target).toString()
    }

    override suspend fun deleteStaged(uri: String): Unit = withContext(Dispatchers.IO) {
        val file = File(Uri.parse(uri).path ?: return@withContext).canonicalFile
        if (file.parentFile == stagingDir.canonicalFile) file.delete()
    }

    override suspend fun hasStaged(uri: String): Boolean = withContext(Dispatchers.IO) {
        val file = Uri.parse(uri).path?.let { File(it).canonicalFile } ?: return@withContext false
        file.parentFile == stagingDir.canonicalFile && file.isFile
    }

    override suspend fun removeStaged(knownUris: Set<String>): Unit = withContext(Dispatchers.IO) {
        val known = knownUris.mapNotNull { Uri.parse(it).lastPathSegment }.toSet()
        stagingDir.listFiles()?.filter { it.name !in known }?.forEach { it.delete() }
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
