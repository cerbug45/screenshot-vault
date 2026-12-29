package com.baris.screenshotvault.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.data.repository.RestoreEntry
import com.baris.screenshotvault.data.repository.RestoreReport
import com.baris.screenshotvault.data.repository.RestoredDetails
import com.baris.screenshotvault.data.reminder.ReminderCenter
import com.baris.screenshotvault.data.vault.Vault
import com.baris.screenshotvault.data.vault.VaultCopy
import com.baris.screenshotvault.core.vault.DamagedStreamException
import com.baris.screenshotvault.core.vault.SecretKind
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
import java.util.zip.ZipInputStream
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

/** PASSWORD: the backup is encrypted and none or a wrong one was given. VAULT: it holds another vault than this device. */
enum class BackupError { INVALID, UNSUPPORTED, NO_SPACE, UNKNOWN, PASSWORD, VAULT }

internal class BackupException(val error: BackupError, val kind: SecretKind? = null) : IOException(error.name)

enum class BackupStep { SAVING, CHECKING, WRITING, READING, RESTORING }

sealed interface BackupState {
    data object Idle : BackupState

    /** [total] is 0 when it is not known how much there is to do. */
    data class Working(val step: BackupStep, val done: Int = 0, val total: Int = 0) : BackupState

    /** [vault] is how many entries of the private vault are in it. */
    data class Exported(
        val saved: Int, val skipped: Int, val textOmitted: Int = 0, val vault: Int = 0, val encrypted: Boolean = false,
    ) : BackupState

    /** [others] are new albums, products, trips and reminders, [vault] new entries of the private vault. */
    data class Imported(
        val restored: Int, val existing: Int, val skipped: Int, val albumsUnmatched: Int = 0, val others: Int = 0, val vault: Int = 0,
    ) : BackupState

    /** The import waits for the password of the backup. [wrong]: the last one did not fit. */
    data class NeedsPassword(val wrong: Boolean) : BackupState

    /** The import waits: the vault in the backup is another one than the vault here, so both secrets are needed, or neither. */
    data class OtherVault(val kind: SecretKind, val ownKind: SecretKind, val wrong: Boolean) : BackupState

    /** The app was closed in the middle of the last backup or restore. */
    data class Interrupted(val restoring: Boolean) : BackupState

    /** [restoring]: an import failed, so nothing was restored. */
    data class Error(val error: BackupError, val restoring: Boolean = false) : BackupState
}

/** How to save. Without a [password] the file can be read by anyone, so the [vault] is only ever saved with one. */
class ExportOptions(val password: CharArray? = null, val vault: VaultCopy? = null) {
    init { require(vault == null || password != null) }
}

/** What to do if the backup holds another vault than this device. */
sealed interface VaultChoice {
    data object Ask : VaultChoice
    data object Skip : VaultChoice
    class Join(val secret: CharArray, val ownSecret: CharArray) : VaultChoice
}

/**
 * A backup is a ZIP of `images/`, `texts/` and, last, `manifest.json`. It is built and checked in the cache before it
 * reaches the chosen file, and checked again before anything is restored from it. A copy cut short has no ZIP
 * directory, so it is rejected. Entry names are only used to find entries, never as file paths.
 *
 * With a password the ZIP is sealed as a whole, see [SealedBackup], and may also hold the private vault in `vault/`. It is
 * sealed while it is being written, so its contents are never on the disk in the clear.
 */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ScreenshotDao,
    private val repository: DefaultScreenshotRepository,
    private val extras: ExtrasStore,
    private val vault: Vault,
    private val reminders: ReminderCenter,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val marks = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow<BackupState>(BackupState.Idle)
    val state = mutableState.asStateFlow()

    /** An import that waits for an answer. Only in memory, like what the user has typed for it. */
    private var waiting: Request? = null

    private class Request(val source: Uri, val password: CharArray?, val vault: VaultChoice)

    /** Clears up after a process that was killed. Nothing was restored then: that happens in one transaction, at the end. */
    private val tidied = scope.launch(Dispatchers.IO) {
        val interrupted = marks.getString(RUNNING, null) ?: return@launch
        File(context.cacheDir, WORK_DIR).deleteRecursively()
        marks.edit().remove(RUNNING).commit()
        mutableState.compareAndSet(BackupState.Idle, BackupState.Interrupted(interrupted == IMPORT))
    }

    fun startExport(target: Uri, options: ExportOptions = ExportOptions()) = launchWork { export(target, options) }

    fun startImport(source: Uri) = launchImport(Request(source, null, VaultChoice.Ask))

    fun answer(password: CharArray) = waiting?.let { launchImport(Request(it.source, password, it.vault)) }

    fun answer(choice: VaultChoice) = waiting?.let { launchImport(Request(it.source, it.password, choice)) }

    /** The import is not wanted after all, or a result has been read. */
    fun dismiss() {
        if (mutableState.value is BackupState.Working) return
        waiting = null
        mutableState.value = BackupState.Idle
    }

    /** The user chose a file, but what to save is no longer known because the app was closed in between. */
    fun discard(target: Uri) {
        scope.launch(Dispatchers.IO) { removeFailed(target, written = false) }
        mutableState.value = BackupState.Error(BackupError.UNKNOWN)
    }

    private fun launchImport(request: Request) {
        launchWork(restoring = true) {
            waiting = null
            try {
                import(request.source, request.password, request.vault)
            } catch (e: BackupException) {
                val question = when (e.error) {
                    BackupError.PASSWORD -> BackupState.NeedsPassword(wrong = request.password != null)
                    BackupError.VAULT -> e.kind?.let { BackupState.OtherVault(it, vault.secretKind ?: it, wrong = request.vault is VaultChoice.Join) }
                    else -> null
                } ?: throw e
                waiting = request
                question
            }
        }
    }

    /** Runs outside the screen, so leaving Settings does not cut a backup short. */
    private fun launchWork(restoring: Boolean = false, work: suspend () -> BackupState) {
        if (mutableState.value is BackupState.Working) return
        progress(if (restoring) BackupStep.READING else BackupStep.SAVING)
        scope.launch {
            tidied.join()
            marks.edit().putString(RUNNING, if (restoring) IMPORT else EXPORT).commit()
            val result = try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                BackupState.Error(e.error, restoring)
            } catch (e: Exception) {
                BackupState.Error(BackupError.UNKNOWN, restoring)
            }
            marks.edit().remove(RUNNING).commit()
            mutableState.value = result
        }
    }

    private fun progress(step: BackupStep, done: Int = 0, total: Int = 0) {
        mutableState.value = BackupState.Working(step, done, total)
    }

    suspend fun export(target: Uri, options: ExportOptions = ExportOptions()): BackupState.Exported = withContext(Dispatchers.IO) {
        var writing = false
        var done = false
        try {
            withWorkFile { work ->
                val password = options.password
                val result = build(work, password, options.vault)
                progress(BackupStep.CHECKING)
                if (password == null) ZipFile(work).use { verify(it) } else verifySealed(work, password, result.entries)
                progress(BackupStep.WRITING)
                writing = true
                val output = context.contentResolver.openOutputStream(target, "wt") ?: throw IOException()
                output.use { out -> work.inputStream().use { it.copyTo(out) } }
                done = true
                BackupLog.done(context)
                result.summary
            }
        } finally {
            if (!done) removeFailed(target, writing)
        }
    }

    private class Built(val summary: BackupState.Exported, val entries: Int)

    private suspend fun build(work: File, password: CharArray?, copy: VaultCopy?): Built {
        val uris = dao.allUris()
        val items = JSONArray()
        // The number of each image in the backup, by its id here.
        val numbers = HashMap<Long, Long>()
        var index = 0
        var textOmitted = 0
        var entries = 0
        var vaultMissing = 0
        val file = work.outputStream().buffered()
        val target = if (password == null) file else SealedBackup.sealing(file, password)
        ZipOutputStream(target).use { zip ->
            // All with one level, although images hardly get smaller: Android 11 writes damaged data after a change of level.
            fun entry(name: String, write: (OutputStream) -> Unit) {
                zip.putNextEntry(ZipEntry(name))
                write(zip)
                zip.closeEntry()
                entries++
            }
            uris.forEachIndexed { position, uri ->
                progress(BackupStep.SAVING, position, uris.size)
                // One row at a time, so recognised text is never all in memory.
                val row = dao.findDuplicate(uri, "") ?: return@forEachIndexed
                // An image the user has since moved or deleted is left out and reported.
                val input = try {
                    context.contentResolver.openInputStream(Uri.parse(row.uri))
                } catch (e: Exception) {
                    null
                } ?: return@forEachIndexed
                val name = "${index++}"
                var complete = false
                entry("images/$name") { out -> complete = input.use { copyIfReadable(it, out) } }
                if (!complete) return@forEachIndexed
                val read = row.extractedText.takeIf { row.ocrStatus == "COMPLETED" }?.toByteArray()
                val text = read?.takeIf { it.size <= MAX_TEXT }
                if (read != null && text == null) textOmitted++
                if (text != null) entry("texts/$name") { it.write(text) }
                val album = row.sourceId?.let { dao.albumUri(it) }
                items.put(manifestItem(name, row, text != null, dao.tagsOf(row.id), album))
                numbers[row.id] = name.toLong()
            }
            copy?.files?.forEach { sealed ->
                // Someone may have deleted the entry since the copy was made.
                val input = try {
                    sealed.inputStream()
                } catch (_: FileNotFoundException) {
                    vaultMissing++
                    return@forEach
                }
                entry("vault/${sealed.name}") { out -> input.use { it.copyTo(out) } }
            }
            val manifest = JSONObject().put("version", BACKUP_V4).put("items", items)
                .put("extras", extras.read().withImages(numbers::get).toJson())
                .put("vault", copy?.toJson())
                .toString().toByteArray()
            if (manifest.size > MAX_MANIFEST) throw BackupException(BackupError.UNSUPPORTED)
            entry(MANIFEST) { it.write(manifest) }
        }
        val summary = BackupState.Exported(
            items.length(), uris.size - items.length() + vaultMissing, textOmitted, copy?.items?.size ?: 0, encrypted = password != null,
        )
        return Built(summary, entries)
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

    suspend fun import(source: Uri, password: CharArray? = null, choice: VaultChoice = VaultChoice.Ask): BackupState.Imported = withContext(Dispatchers.IO) {
        withWorkFile { work ->
            progress(BackupStep.READING)
            val input = context.contentResolver.openInputStream(source) ?: throw FileNotFoundException()
            var isSealed = false
            try {
                input.buffered().use { from ->
                    from.mark(SealedBackup.headBytes)
                    val head = ByteArray(SealedBackup.headBytes)
                    var count = 0
                    while (count < head.size) count += from.read(head, count, head.size - count).takeIf { it > 0 } ?: break
                    from.reset()
                    isSealed = SealedBackup.isSealed(head)
                    val plain = if (!isSealed) from
                    else SealedBackup.opening(from, password ?: throw BackupException(BackupError.PASSWORD))
                    work.outputStream().use { plain.copyTo(it) }
                }
                ZipFile(work).use { restoreFrom(it, isSealed, choice) }
            } catch (e: ZipException) {
                throw BackupException(BackupError.INVALID)
            } catch (e: JSONException) {
                throw BackupException(BackupError.INVALID)
            } catch (e: DamagedStreamException) {
                throw BackupException(BackupError.INVALID)
            }
        }
    }

    private suspend fun restoreFrom(zip: ZipFile, isSealed: Boolean, choice: VaultChoice): BackupState.Imported {
        // The whole file is checked first, so a damaged backup changes nothing.
        verify(zip)
        val manifest = JSONObject(zip.readText(MANIFEST, MAX_MANIFEST))
        val version = manifest.getInt("version")
        if (version !in BACKUP_V2..BACKUP_V4) throw BackupException(BackupError.UNSUPPORTED)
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
        val more = if (version >= BACKUP_V4) readExtras(manifest.getJSONObject("extras")) else Extras()
        // The app only writes a vault into an encrypted file. One in an open file was put there by someone else.
        if (manifest.has("vault") && !isSealed) throw BackupException(BackupError.INVALID)
        val vaultCopy = manifest.optJSONObject("vault")?.let { chosenVault(readVault(it), choice) }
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
        var others = 0
        var vaultEntries = 0
        suspend fun restore(addVault: suspend () -> Int): RestoreReport {
            progress(BackupStep.RESTORING, 0, entries.size)
            return repository.restoreAll(entries, { progress(BackupStep.RESTORING, it, entries.size) }) { ids ->
                val byNumber = parsed.indices.associate { parsed[it].id.toLongOrNull() to ids[it] }
                others = extras.add(more.withImages(byNumber::get))
                vaultEntries = addVault()
            }
        }
        val report = try {
            if (vaultCopy == null) restore { 0 } else vault.takeCopy(vaultCopy, zip.vaultFiles(), ::restore)
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException(if (e.isDiskFull()) BackupError.NO_SPACE else BackupError.UNKNOWN)
        }
        // The restore is committed: a scheduling problem must not report it as failed. The next start resumes.
        withContext(NonCancellable) {
            runCatching { repository.resumeOcr() }
            runCatching { reminders.check() }
        }
        return BackupState.Imported(report.restored, report.existing, report.skipped, report.albumsUnmatched, others, vaultEntries)
    }

    /** The vault of a backup as it can be added here, or null if the user does not want it. */
    private suspend fun chosenVault(copy: VaultCopy, choice: VaultChoice): VaultCopy? = when {
        !vault.isOther(copy) -> copy
        choice is VaultChoice.Skip -> null
        choice is VaultChoice.Join -> vault.convert(copy, choice.secret, choice.ownSecret) ?: throw BackupException(BackupError.VAULT, copy.kind)
        else -> throw BackupException(BackupError.VAULT, copy.kind)
    }

    private fun ZipFile.vaultFiles(): Map<String, (OutputStream) -> Unit> = entries().asSequence().filter { it.name.startsWith(VAULT) }.associate { entry ->
        entry.name.removePrefix(VAULT) to { out -> getInputStream(entry).use { it.copyTo(out) } }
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

    /** Opens the file with the password once more and reads all of it. */
    private fun verifySealed(work: File, password: CharArray, entries: Int) {
        var found = 0
        SealedBackup.opening(work.inputStream().buffered(), password).use { plain ->
            val zip = ZipInputStream(plain)
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            // Reading an entry to its end checks its size and checksum.
            while (zip.nextEntry != null) {
                while (zip.read(buffer) >= 0) Unit
                found++
            }
            // Only the very end says that nothing is missing.
            while (plain.read(buffer) >= 0) Unit
        }
        if (found != entries) throw BackupException(BackupError.UNKNOWN)
    }

    private fun ZipFile.readText(name: String, limit: Int): String {
        val entry = getEntry(name) ?: throw BackupException(BackupError.INVALID)
        if (entry.size > limit) throw BackupException(BackupError.UNSUPPORTED)
        return getInputStream(entry).use { it.readBytes() }.decodeToString()
    }

    /** A scratch file that is removed afterwards, along with anything a killed process left there. */
    private suspend fun <T> withWorkFile(block: suspend (File) -> T): T {
        tidied.join()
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
        const val VAULT = "vault/"
        const val RUNNING = "running"
        const val EXPORT = "EXPORT"
        const val IMPORT = "IMPORT"
        const val WORK_DIR = "backup-work"
        const val MAX_MANIFEST = 32 * 1024 * 1024
        const val MAX_TEXT = 4 * 1024 * 1024
    }
}
