package com.baris.screenshotvault.data.removal

import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.baris.screenshotvault.core.database.FileRow
import com.baris.screenshotvault.core.database.InsightDao
import com.baris.screenshotvault.core.database.STORAGE_COPY
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What removing images comes down to. [ownBytes] are taken up by copies the app has made and are free as soon as the images
 * leave the app. [originalBytes] are files on the device that only go if the user wants that as well: [direct] by the app
 * itself, [toAsk] after Android has asked. Nothing is counted twice, and no file that another image in the app still shows.
 */
data class RemovalPlan(
    val rows: List<FileRow>,
    val ownBytes: Long,
    val originalBytes: Long,
    val direct: Set<Long>,
    val toAsk: Map<Long, Uri>,
) {
    val originals: Int get() = direct.size + toAsk.size

    fun frees(withOriginals: Boolean): Long = ownBytes + if (withOriginals) originalBytes else 0
}

/** [freed] is the size of the files that are really gone. */
data class RemovalResult(val removed: Int = 0, val failed: Int = 0, val freed: Long = 0) {
    operator fun plus(other: RemovalResult) = RemovalResult(removed + other.removed, failed + other.failed, freed + other.freed)
}

/** Takes images out of the app and, if the user wants that, their files off the device. */
class ImageRemover @Inject constructor(
    @ApplicationContext private val context: Context,
    private val insights: InsightDao,
    private val repository: ScreenshotRepository,
) {
    private val resolver get() = context.contentResolver
    private val user = Process.myUid() / 100_000

    suspend fun plan(ids: Collection<Long>): RemovalPlan = withContext(Dispatchers.IO) {
        val wanted = ids.toSet()
        val (chosen, kept) = insights.files().partition { it.id in wanted }
        val writable = resolver.persistedUriPermissions.filter { it.isWritePermission }.map { "${it.uri}/document/" }
        val sizes = chosen.filter { it.storageType != STORAGE_COPY }.mapTo(HashSet()) { it.fileSize }
        // The same file can be in the app twice, once picked and once through its folder. Only equal sizes are worth asking about.
        val shown = kept.filter { it.storageType != STORAGE_COPY && it.fileSize in sizes }.mapNotNullTo(HashSet()) { nameOf(it.uri) }
        val direct = mutableSetOf<Long>()
        val toAsk = mutableMapOf<Long, Uri>()
        val counted = HashSet<String>()
        var own = 0L
        var originals = 0L
        for (row in chosen) {
            if (row.storageType == STORAGE_COPY) {
                own += row.fileSize
                continue
            }
            val name = nameOf(row.uri) ?: continue
            if (name in shown) continue
            val media = mediaUri(row.uri)
            when {
                writable.any { row.uri.startsWith(it) } -> direct += row.id
                media != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> toAsk[row.id] = media
                else -> continue
            }
            if (counted.add(name)) originals += row.fileSize
        }
        RemovalPlan(chosen, own, originals, direct, toAsk)
    }

    /** The file as the media library knows it, if it does. */
    private fun mediaUri(uri: String): Uri? = when (val origin = Origin.of(uri, user)) {
        is Origin.Media -> ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, origin.id)
        Origin.File -> if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) null else runCatching { MediaStore.getMediaUri(context, Uri.parse(uri)) }.getOrNull()
        Origin.Elsewhere -> null
    }

    /** The same for two addresses of one file. Null if the file is not on the device or cannot be told. */
    private fun nameOf(uri: String): String? = mediaUri(uri)?.lastPathSegment ?: if (Origin.of(uri, user) == Origin.File) uri.substringAfter("/document/") else null

    /** Android's own question about deleting these files for good. */
    @RequiresApi(Build.VERSION_CODES.R)
    fun request(uris: Collection<Uri>): IntentSender = MediaStore.createDeleteRequest(resolver, uris).intentSender

    /** Takes [row] out of the app, with its file if [withOriginal]. If that does not go, the image stays in the app as well. */
    suspend fun remove(row: FileRow, plan: RemovalPlan, withOriginal: Boolean): RemovalResult = try {
        var freed = if (row.storageType == STORAGE_COPY) row.fileSize else 0
        val hasOriginal = row.id in plan.direct || row.id in plan.toAsk
        if (withOriginal && hasOriginal) {
            val isGone = if (row.id in plan.direct) deleteDocument(row.uri) else isGone(row.uri)
            if (!isGone) return RemovalResult(failed = 1)
            freed = row.fileSize
        }
        repository.delete(row.id)
        RemovalResult(removed = 1, freed = freed)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        RemovalResult(failed = 1)
    }

    private suspend fun deleteDocument(uri: String): Boolean = withContext(Dispatchers.IO) {
        try {
            DocumentsContract.deleteDocument(resolver, Uri.parse(uri))
        } catch (_: Exception) {
            // The provider may refuse, or the file is already gone.
            isGone(uri)
        }
    }

    private suspend fun isGone(uri: String): Boolean = withContext(Dispatchers.IO) {
        try {
            resolver.openFileDescriptor(Uri.parse(uri), "r").use { it == null }
        } catch (_: FileNotFoundException) {
            true
        } catch (_: SecurityException) {
            // The permission goes with the file.
            true
        } catch (_: Exception) {
            false
        }
    }
}
