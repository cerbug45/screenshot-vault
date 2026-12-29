package com.baris.screenshotvault.data.vault

import android.content.Context
import android.net.Uri
import com.baris.screenshotvault.core.database.Traces
import com.baris.screenshotvault.core.database.VaultDao
import com.baris.screenshotvault.core.vault.VaultEntry
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.domain.model.ImportResult
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Moves images between the archive and the vault. */
class VaultTransfer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val vault: Vault,
    private val dao: VaultDao,
    private val repository: ScreenshotRepository,
    private val store: ImageStore,
    private val traces: Traces,
) {
    suspend fun canDeleteOriginal(item: Screenshot): Boolean = store.canDeleteOriginal(item.uri)

    /**
     * The archive only lets go of the image once a checked copy is in the vault. An interruption in between leaves it in
     * both places, never in none. False if [deleteOriginal] was asked for and did not work.
     */
    suspend fun moveIn(item: Screenshot, deleteOriginal: Boolean): Boolean {
        vault.takeIn(item)
        return withContext(NonCancellable) {
            val deleted = !deleteOriginal || store.deleteOriginal(item.uri)
            repository.delete(item.id)
            traces.wipeLater()
            deleted
        }
    }

    /** Imports the image like any other one, so that it is read and filed again, and then takes it out of the vault. */
    suspend fun putBack(entry: VaultEntry) = withContext(Dispatchers.IO) {
        val image = checkNotNull(entry.image)
        val folder = File(context.cacheDir, OUT).apply { mkdirs() }
        // The name it had, but nothing that could lead out of the folder.
        val file = File(folder, entry.title.substringAfterLast('/').ifBlank { "image" })
        try {
            file.outputStream().use { output -> vault.open(image).use { it.copyTo(output) } }
            when (repository.importImage(Uri.fromFile(file).toString())) {
                ImportResult.Imported, ImportResult.Duplicate -> withContext(NonCancellable) { vault.delete(entry) }
                else -> throw IOException("not imported")
            }
        } finally {
            withContext(NonCancellable) { folder.deleteRecursively() }
        }
        Unit
    }

    /** What an entry needs to find its image again, even after a restore has given it another id. */
    suspend fun withSource(entry: VaultEntry, item: Screenshot): VaultEntry = entry.copy(sourceId = item.id, sourceHash = dao.hashOf(item.id))

    companion object {
        private const val OUT = "vault-out"

        /** An open image of the vault must not outlive a process that was killed while putting it back. Call at start. */
        fun tidyUp(context: Context) {
            File(context.cacheDir, OUT).deleteRecursively()
        }
    }
}
