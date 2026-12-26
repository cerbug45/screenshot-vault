package com.baris.screenshotvault.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.data.repository.RestoredDetails
import com.baris.screenshotvault.di.ApplicationScope
import com.baris.screenshotvault.domain.model.Category
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

enum class BackupError { INVALID, UNSUPPORTED, NO_SPACE, UNKNOWN }

private class BackupException(val error: BackupError) : IOException(error.name)

sealed interface BackupState {
    data object Idle : BackupState
    data object Working : BackupState
    data class Exported(val saved: Int, val skipped: Int) : BackupState
    data class Imported(val restored: Int, val existing: Int, val failed: Int) : BackupState
    data class Error(val error: BackupError) : BackupState
}

/**
 * A backup is a ZIP of `images/`, `texts/` and, last, `manifest.json`. It is built and checked in the cache before it
 * reaches the chosen file, and checked again before anything is restored from it. A copy cut short has no ZIP
 * directory, so it is rejected. Entry names are only used to find entries, never as file paths.
 */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ScreenshotDao,
    private val repository: DefaultScreenshotRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow<BackupState>(BackupState.Idle)
    val state = mutableState.asStateFlow()

    fun startExport(target: Uri) = launchWork { export(target) }

    fun startImport(source: Uri) = launchWork { import(source) }

    /** Runs outside the screen, so leaving Settings does not cut a backup short. */
    private fun launchWork(work: suspend () -> BackupState) {
        if (mutableState.value == BackupState.Working) return
        mutableState.value = BackupState.Working
        scope.launch {
            mutableState.value = try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                BackupState.Error(e.error)
            } catch (e: Exception) {
                BackupState.Error(BackupError.UNKNOWN)
            }
        }
    }

    suspend fun export(target: Uri): BackupState.Exported = withContext(Dispatchers.IO) {
        var writing = false
        var done = false
        try {
            withWorkFile { work ->
                val result = build(work)
                ZipFile(work).use { verify(it) }
                writing = true
                val output = context.contentResolver.openOutputStream(target, "wt") ?: throw IOException()
                output.use { out -> work.inputStream().use { it.copyTo(out) } }
                done = true
                result
            }
        } finally {
            if (!done) removeFailed(target, writing)
        }
    }

    private suspend fun build(work: File): BackupState.Exported {
        val uris = dao.allUris()
        val items = JSONArray()
        var index = 0
        ZipOutputStream(work.outputStream().buffered()).use { zip ->
            for (uri in uris) {
                // One row at a time, so recognised text is never all in memory.
                val row = dao.findDuplicate(uri, "") ?: continue
                // An image the user has since moved or deleted is left out and reported.
                val input = try {
                    context.contentResolver.openInputStream(Uri.parse(row.uri))
                } catch (e: Exception) {
                    null
                } ?: continue
                val name = "${index++}"
                zip.putNextEntry(ZipEntry("images/$name"))
                val complete = input.use { copyIfReadable(it, zip) }
                zip.closeEntry()
                if (!complete) continue
                val text = row.extractedText.takeIf { row.ocrStatus == "COMPLETED" }?.toByteArray()
                    ?.takeIf { it.size <= MAX_TEXT }
                if (text != null) {
                    zip.putNextEntry(ZipEntry("texts/$name"))
                    zip.write(text)
                    zip.closeEntry()
                }
                items.put(
                    JSONObject()
                        .put("id", name)
                        .put("name", row.displayName)
                        .put("mime", row.mimeType)
                        .put("added", row.dateAdded)
                        .put("modified", row.dateModified)
                        .put("favorite", row.isFavorite)
                        .put("category", if (row.categoryIsManual) row.categoryId ?: 0L else 0L)
                        .put("hasText", text != null),
                )
            }
            val manifest = JSONObject().put("version", VERSION).put("items", items).toString().toByteArray()
            if (manifest.size > MAX_MANIFEST) throw BackupException(BackupError.UNSUPPORTED)
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifest)
            zip.closeEntry()
        }
        return BackupState.Exported(items.length(), uris.size - items.length())
    }

    /** False if the source failed part way. Failures to write are not caught: they end the export. */
    private fun copyIfReadable(input: InputStream, out: OutputStream): Boolean {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = try {
                input.read(buffer)
            } catch (e: IOException) {
                return false
            }
            if (count < 0) return true
            out.write(buffer, 0, count)
        }
    }

    /**
     * Removes what a failed export left behind. A file that already had content and was never written to is someone's
     * earlier backup, so it stays.
     */
    private fun removeFailed(target: Uri, written: Boolean) {
        try {
            val empty = context.contentResolver.openAssetFileDescriptor(target, "r")?.use { it.length == 0L } == true
            if (written || empty) DocumentsContract.deleteDocument(context.contentResolver, target)
        } catch (e: Exception) {
            // The provider cannot delete. A partial file is still rejected on import.
        }
    }

    suspend fun import(source: Uri): BackupState.Imported = withContext(Dispatchers.IO) {
        withWorkFile { work ->
            val input = context.contentResolver.openInputStream(source) ?: throw FileNotFoundException()
            input.use { from -> work.outputStream().use { from.copyTo(it) } }
            try {
                ZipFile(work).use { restoreFrom(it) }
            } catch (e: ZipException) {
                throw BackupException(BackupError.INVALID)
            } catch (e: JSONException) {
                throw BackupException(BackupError.INVALID)
            }
        }
    }

    private suspend fun restoreFrom(zip: ZipFile): BackupState.Imported {
        // The whole file is checked first, so a damaged backup changes nothing.
        verify(zip)
        val manifest = JSONObject(zip.readText(MANIFEST, MAX_MANIFEST))
        if (manifest.getInt("version") != VERSION) throw BackupException(BackupError.UNSUPPORTED)
        val array = manifest.getJSONArray("items")
        val items = (0 until array.length()).map { array.getJSONObject(it) }
        // Every item is read before the first is restored, so a faulty manifest changes nothing either.
        val parsed = items.map { item ->
            val id = item.getString("id")
            val image = zip.getEntry("images/$id") ?: throw BackupException(BackupError.INVALID)
            val textEntry = if (item.getBoolean("hasText")) {
                zip.getEntry("texts/$id") ?: throw BackupException(BackupError.INVALID)
            } else {
                null
            }
            if (textEntry != null && textEntry.size > MAX_TEXT) throw BackupException(BackupError.UNSUPPORTED)
            val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(item.getString("mime")) ?: "img"
            val details = RestoredDetails(
                displayName = item.getString("name"),
                dateAdded = item.getLong("added"),
                dateModified = item.getLong("modified"),
                favorite = item.getBoolean("favorite"),
                manualCategory = Category.fromId(item.getLong("category")),
                text = null,
            )
            Parsed(id, image, extension, textEntry != null, details)
        }
        var restored = 0
        var existing = 0
        var failed = 0
        try {
            for ((id, image, extension, hasText, saved) in parsed) {
                val temp = File(context.cacheDir, "$WORK_DIR/restore.$extension")
                // Text is read one item at a time.
                val details = if (hasText) saved.copy(text = zip.readText("texts/$id", MAX_TEXT)) else saved
                // The extracted image and the library's copy of it both need room.
                if (image.size > context.cacheDir.usableSpace / 2) throw BackupException(BackupError.NO_SPACE)
                try {
                    zip.getInputStream(image).use { from -> temp.outputStream().use { from.copyTo(it) } }
                    if (repository.restore(Uri.fromFile(temp).toString(), details)) restored++ else existing++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                } finally {
                    temp.delete()
                }
            }
        } finally {
            // One request for everything restored, also if the restore stopped part way.
            withContext(NonCancellable) { repository.resumeOcr() }
        }
        return BackupState.Imported(restored, existing, failed)
    }

    private data class Parsed(
        val id: String,
        val image: ZipEntry,
        val extension: String,
        val hasText: Boolean,
        val details: RestoredDetails,
    )

    /** Reads every entry to the end and compares its size and checksum with the ZIP directory. */
    private fun verify(zip: ZipFile) {
        if (zip.getEntry(MANIFEST) == null) throw BackupException(BackupError.INVALID)
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        for (entry in zip.entries()) {
            val crc = CRC32()
            var size = 0L
            zip.getInputStream(entry).use {
                while (true) {
                    val count = it.read(buffer)
                    if (count < 0) break
                    size += count
                    if (size > entry.size) throw BackupException(BackupError.INVALID)
                    crc.update(buffer, 0, count)
                }
            }
            if (size != entry.size || crc.value != entry.crc) throw BackupException(BackupError.INVALID)
        }
    }

    private fun ZipFile.readText(name: String, limit: Int): String {
        val entry = getEntry(name) ?: throw BackupException(BackupError.INVALID)
        if (entry.size > limit) throw BackupException(BackupError.UNSUPPORTED)
        return getInputStream(entry).use { it.readBytes() }.decodeToString()
    }

    /** A scratch file that is removed afterwards, along with anything a killed process left there. */
    private suspend fun <T> withWorkFile(block: suspend (File) -> T): T {
        val directory = File(context.cacheDir, WORK_DIR)
        directory.deleteRecursively()
        if (!directory.mkdirs()) throw IOException()
        try {
            return block(File(directory, "backup.zip"))
        } catch (e: IOException) {
            if (e !is BackupException && directory.usableSpace < LOW_SPACE) throw BackupException(BackupError.NO_SPACE)
            throw e
        } finally {
            directory.deleteRecursively()
        }
    }

    private companion object {
        const val MANIFEST = "manifest.json"
        const val WORK_DIR = "backup-work"
        const val VERSION = 2
        const val MAX_MANIFEST = 32 * 1024 * 1024
        const val MAX_TEXT = 4 * 1024 * 1024
        const val LOW_SPACE = 16L * 1024 * 1024
    }
}
