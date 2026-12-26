package com.baris.screenshotvault.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.data.repository.RestoreEntry
import com.baris.screenshotvault.data.repository.RestoredDetails
import com.baris.screenshotvault.di.ApplicationScope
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

internal class BackupException(val error: BackupError) : IOException(error.name)

sealed interface BackupState {
    data object Idle : BackupState
    data object Working : BackupState
    data class Exported(val saved: Int, val skipped: Int, val textOmitted: Int = 0) : BackupState
    data class Imported(val restored: Int, val existing: Int, val skipped: Int, val albumsUnmatched: Int = 0) : BackupState
    /** [restoring]: an import failed, so nothing was restored. */
    data class Error(val error: BackupError, val restoring: Boolean = false) : BackupState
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

    fun startImport(source: Uri) = launchWork(restoring = true) { import(source) }

    /** Runs outside the screen, so leaving Settings does not cut a backup short. */
    private fun launchWork(restoring: Boolean = false, work: suspend () -> BackupState) {
        if (mutableState.value == BackupState.Working) return
        mutableState.value = BackupState.Working
        scope.launch {
            mutableState.value = try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                BackupState.Error(e.error, restoring)
            } catch (e: Exception) {
                BackupState.Error(BackupError.UNKNOWN, restoring)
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
        var textOmitted = 0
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
                val read = row.extractedText.takeIf { row.ocrStatus == "COMPLETED" }?.toByteArray()
                val text = read?.takeIf { it.size <= MAX_TEXT }
                if (read != null && text == null) textOmitted++
                if (text != null) {
                    zip.putNextEntry(ZipEntry("texts/$name"))
                    zip.write(text)
                    zip.closeEntry()
                }
                val album = row.sourceId?.let { dao.albumUri(it) }
                items.put(manifestItem(name, row, text != null, dao.tagsOf(row.id), album))
            }
            val manifest = JSONObject().put("version", BACKUP_V3).put("items", items).toString().toByteArray()
            if (manifest.size > MAX_MANIFEST) throw BackupException(BackupError.UNSUPPORTED)
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifest)
            zip.closeEntry()
        }
        return BackupState.Exported(items.length(), uris.size - items.length(), textOmitted)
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
        val version = manifest.getInt("version")
        if (version != BACKUP_V2 && version != BACKUP_V3) throw BackupException(BackupError.UNSUPPORTED)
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
            val details = readItem(item, version)
            Parsed(id, image, extension, textEntry != null, details)
        }
        val entries = parsed.map { (id, image, extension, hasText, saved) ->
            val temp = File(context.cacheDir, "$WORK_DIR/restore.$extension")
            RestoreEntry(
                details = saved,
                extract = {
                    // The extracted image and the library's copy of it both need room.
                    if (image.size > context.cacheDir.usableSpace / 2) throw BackupException(BackupError.NO_SPACE)
                    zip.getInputStream(image).use { from -> temp.outputStream().use { from.copyTo(it) } }
                    Uri.fromFile(temp).toString()
                },
                release = { temp.delete() },
                text = { if (hasText) zip.readText("texts/$id", MAX_TEXT) else null },
            )
        }
        val report = try {
            repository.restoreAll(entries)
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException(if (e.isDiskFull()) BackupError.NO_SPACE else BackupError.UNKNOWN)
        }
        // The restore is committed: a scheduling problem must not report it as failed. The next start resumes.
        withContext(NonCancellable) { runCatching { repository.resumeOcr() } }
        return BackupState.Imported(report.restored, report.existing, report.skipped, report.albumsUnmatched)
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
        } catch (e: Exception) {
            if (e !is BackupException && e.isDiskFull()) throw BackupException(BackupError.NO_SPACE)
            throw e
        } finally {
            directory.deleteRecursively()
        }
    }

    private companion object {
        const val MANIFEST = "manifest.json"
        const val WORK_DIR = "backup-work"
        const val MAX_MANIFEST = 32 * 1024 * 1024
        const val MAX_TEXT = 4 * 1024 * 1024
    }
}
