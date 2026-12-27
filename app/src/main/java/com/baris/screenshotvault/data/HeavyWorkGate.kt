package com.baris.screenshotvault.data

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import com.baris.screenshotvault.core.database.ImportDao
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps importing, text recognition and looking at pictures from running at once. Who goes first is read from the queue
 * table, so it holds after a restart; the lock only covers the items each side is working on in this process.
 */
@Singleton
class HeavyWorkGate @Inject constructor(private val dao: ImportDao) {
    private val lock = Mutex()

    suspend fun importRunning(): Boolean = dao.runningCount() > 0

    suspend fun <T> exclusive(block: suspend () -> T): T = lock.withLock { block() }

    /** For several images of one kind of work at once. The first one in takes the lock, the last one out gives it back. */
    inner class Shared {
        private val counting = Mutex()
        private var inside = 0

        suspend fun <T> enter(block: suspend () -> T): T {
            counting.withLock {
                if (inside == 0) lock.lock()
                inside++
            }
            try {
                return block()
            } finally {
                withContext(NonCancellable) { counting.withLock { if (--inside == 0) lock.unlock() } }
            }
        }
    }
}
