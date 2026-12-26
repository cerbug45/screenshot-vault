package com.baris.screenshotvault.data.backup

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.data.repository.RestoredDetails
import com.baris.screenshotvault.di.ApplicationScope
import com.baris.screenshotvault.domain.model.Category
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

sealed interface BackupState {
    data object Idle : BackupState
    data object Working : BackupState
    data class Exported(val saved: Int, val skipped: Int) : BackupState
    data class Imported(val restored: Int, val existing: Int, val failed: Int) : BackupState
    data object Error : BackupState
}

/**
 * A backup is a ZIP with `manifest.json` first and the images under `images/`. Entry names are only used to match
 * images with the manifest, never as file paths.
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

    fun startExport(target: Uri) = run { export(target) }

    fun startImport(source: Uri) = run { import(source) }

    /** Runs outside the screen, so leaving Settings does not cut a backup short. */
    private fun run(work: suspend () -> BackupState) {
        if (mutableState.value == BackupState.Working) return
        mutableState.value = BackupState.Working
        scope.launch {
            mutableState.value = try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BackupState.Error
            }
        }
    }

    suspend fun export(target: Uri): BackupState.Exported = withContext(Dispatchers.IO) {
        val rows = dao.allUris().mapNotNull { dao.findDuplicate(it, "") }
        val items = JSONArray()
        rows.forEachIndexed { index, row ->
            items.put(
                JSONObject()
                    .put("file", "images/$index")
                    .put("name", row.displayName)
                    .put("mime", row.mimeType)
                    .put("added", row.dateAdded)
                    .put("modified", row.dateModified)
                    .put("favorite", row.isFavorite)
                    .put("category", if (row.categoryIsManual) row.categoryId ?: 0L else 0L)
                    .put("text", if (row.ocrStatus == "COMPLETED") row.extractedText else JSONObject.NULL),
            )
        }
        var saved = 0
        val output = context.contentResolver.openOutputStream(target, "wt") ?: throw IOException()
        ZipOutputStream(output.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(JSONObject().put("version", VERSION).put("items", items).toString().toByteArray())
            rows.forEachIndexed { index, row ->
                // An image the user has since moved or deleted is left out and reported.
                val input = try {
                    context.contentResolver.openInputStream(Uri.parse(row.uri))
                } catch (e: Exception) {
                    null
                } ?: return@forEachIndexed
                input.use {
                    zip.putNextEntry(ZipEntry("images/$index"))
                    it.copyTo(zip)
                }
                saved++
            }
        }
        BackupState.Exported(saved, rows.size - saved)
    }

    suspend fun import(source: Uri): BackupState.Imported = withContext(Dispatchers.IO) {
        var restored = 0
        var existing = 0
        var failed = 0
        val input = context.contentResolver.openInputStream(source) ?: throw IOException()
        ZipInputStream(input.buffered()).use { zip ->
            if (zip.nextEntry?.name != MANIFEST) throw IOException("not a backup")
            val manifest = JSONObject(zip.readLimited(MAX_MANIFEST).decodeToString())
            if (manifest.getInt("version") != VERSION) throw IOException("unknown version")
            val array = manifest.getJSONArray("items")
            val waiting = (0 until array.length()).map { array.getJSONObject(it) }
                .associateBy { it.getString("file") }.toMutableMap()
            while (true) {
                val entry = zip.nextEntry ?: break
                val item = waiting.remove(entry.name) ?: continue
                val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(item.getString("mime")) ?: "img"
                val temp = File(context.cacheDir, "restore.$extension")
                try {
                    temp.outputStream().use { zip.copyLimited(it, MAX_IMAGE) }
                    val details = RestoredDetails(
                        displayName = item.getString("name"),
                        dateAdded = item.getLong("added"),
                        dateModified = item.getLong("modified"),
                        favorite = item.getBoolean("favorite"),
                        manualCategory = Category.fromId(item.getLong("category")),
                        text = if (item.isNull("text")) null else item.getString("text"),
                    )
                    if (repository.restore(Uri.fromFile(temp).toString(), details)) restored++ else existing++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                } finally {
                    temp.delete()
                }
            }
            failed += waiting.size
        }
        BackupState.Imported(restored, existing, failed)
    }

    private fun InputStream.readLimited(limit: Long): ByteArray =
        java.io.ByteArrayOutputStream().also { copyLimited(it, limit) }.toByteArray()

    private fun InputStream.copyLimited(out: OutputStream, limit: Long) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = read(buffer)
            if (count < 0) return
            total += count
            if (total > limit) throw IOException("entry too large")
            out.write(buffer, 0, count)
        }
    }

    private companion object {
        const val MANIFEST = "manifest.json"
        const val VERSION = 1
        const val MAX_MANIFEST = 32L * 1024 * 1024
        const val MAX_IMAGE = 64L * 1024 * 1024
    }
}
