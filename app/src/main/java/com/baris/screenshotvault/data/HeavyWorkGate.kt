package com.baris.screenshotvault.data

import com.baris.screenshotvault.core.database.ImportDao
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps importing and text recognition from running at once. Who goes first is read from the queue table, so it holds
 * after a restart; the lock only covers the item each side is working on in this process.
 */
@Singleton
class HeavyWorkGate @Inject constructor(private val dao: ImportDao) {
    private val lock = Mutex()

    suspend fun importRunning(): Boolean = dao.runningCount() > 0

    suspend fun <T> exclusive(block: suspend () -> T): T = lock.withLock { block() }
}
