package com.baris.screenshotvault.core.database

import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import com.baris.screenshotvault.di.ApplicationScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What deleting a row leaves behind. The free pages are overwritten (secure_delete), but the words of a deleted text stay in
 * the search index until it is merged, and in the log of recent changes until that is emptied. Neither can be seen in the
 * app; someone with the files could still read them.
 */
@Singleton
class Traces @Inject constructor(private val database: VaultDatabase, @ApplicationScope private val scope: CoroutineScope) {
    private val wiping = Mutex()

    /** For what must be gone for good, such as an image that has moved to the vault. Takes its time, so nobody waits for it. */
    fun wipeLater() {
        scope.launch { runCatching { wipe() } }
    }

    internal suspend fun wipe() = wiping.withLock {
        database.useWriterConnection { connection ->
            connection.executeSQL("INSERT INTO screenshot_fts(screenshot_fts) VALUES('optimize')")
            // Leaves the log as it is while something still reads from it. Then the next wipe or the next start empties it.
            connection.usePrepared("PRAGMA wal_checkpoint(TRUNCATE)") { it.step() }
        }
        Unit
    }
}
