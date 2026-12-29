package com.baris.screenshotvault.core.share

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/**
 * Copies on their way to another app. Each gets a folder of its own, so that a name can be used twice, and the other app may
 * read that one file only. Copies are removed after a day: the other app may take its time to send one.
 */
object Outbox {
    private const val DIR = "outbox"
    private const val DAY_MS = 86_400_000L

    /** An empty place for a file that will be called [name]. */
    fun newFile(context: Context, name: String): File =
        File(File(context.cacheDir, DIR), UUID.randomUUID().toString()).apply { mkdirs() }.resolve(clean(name))

    /** Nothing in a name may lead out of the folder, and other apps have to be able to deal with it. */
    internal fun clean(name: String): String =
        name.substringAfterLast('/').replace(Regex("""[^\p{L}\p{N}._ -]"""), "_").trim('.', ' ').takeLast(80).ifBlank { "image" }

    fun uriOf(context: Context, file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    /** Opens [target], or else the system's share sheet. False if there is no app to share with. */
    fun share(context: Context, files: List<File>, mimeType: String, target: String? = null): Boolean {
        if (files.isEmpty()) return false
        val uris = files.map { uriOf(context, it) }
        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        // The grant follows the clip, also through the share sheet to the app that is chosen there.
        intent.setType(mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        if (target != null) {
            try {
                context.startActivity(Intent(intent).setPackage(target))
                Messengers.used(context, target)
                return true
            } catch (_: ActivityNotFoundException) {
                // Not every app takes every kind of file, or several at once. The user can still choose another.
            }
        }
        return try {
            context.startActivity(Intent.createChooser(intent, null))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    /** Removes the copies that are older than [age]. */
    fun clear(context: Context, age: Long = DAY_MS) {
        val limit = System.currentTimeMillis() - age
        File(context.cacheDir, DIR).listFiles().orEmpty().filter { it.lastModified() <= limit }.forEach { it.deleteRecursively() }
    }
}
