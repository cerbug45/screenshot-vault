package com.baris.screenshotvault

import com.baris.screenshotvault.core.premium.Entitlements
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.importing.FolderImage
import com.baris.screenshotvault.data.importing.FolderSources
import com.baris.screenshotvault.data.importing.FolderWatch
import com.baris.screenshotvault.data.importing.ImportManager
import com.baris.screenshotvault.data.importing.ImportProcessor
import com.baris.screenshotvault.data.importing.WatchList
import com.baris.screenshotvault.data.importing.WatchScheduler
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FolderWatchTest {
    private class Folders : WatchList {
        override val folders = MutableStateFlow<Map<Long, Long>>(emptyMap())
        override fun set(sourceId: Long, since: Long?) { folders.value = if (since == null) folders.value - sourceId else folders.value + (sourceId to since) }
    }

    private val dao = FakeDao()
    private val store = FakeStore()
    private val queue = FakeImportDao(dao)
    private val access = FakeFolderAccess()
    private val sources = FolderSources(queue, access)
    private val list = Folders()
    private var premium = true
    private var scheduled = false

    private fun TestScope.watch(): FolderWatch {
        val repository = DefaultScreenshotRepository(dao, store, FakeScheduler())
        val processor = ImportProcessor(queue, store, repository, HeavyWorkGate(queue))
        val imports = ImportManager(repository, queue, processor, FakeImportScheduler(backgroundScope, processor), sources, FakeScheduler(), backgroundScope)
        return FolderWatch(
            list, queue, access, imports, Entitlements { premium },
            object : WatchScheduler { override fun set(active: Boolean) { scheduled = active } },
        )
    }

    private fun names() = dao.rows.value.map { it.uri }.toSet()

    @Test
    fun onlyWhatIsNewComesInAndOnlyOnce() = runTest {
        val watch = watch()
        val id = checkNotNull(sources.add(TREE))
        watch.watch(id, true)
        assertTrue(scheduled)
        val start = checkNotNull(list.folders.value[id])
        access.images[TREE] = listOf(FolderImage("content://new", "new", start + 5), FolderImage("content://old", "old", start - 5))
        assertEquals(1, watch.check())
        runCurrent()
        assertEquals(setOf("content://new"), names())
        // The clock of this machine may still be behind the file's; it is then found again, but not added twice.
        list.set(id, start + 5)
        assertEquals(0, watch.check())
    }

    @Test
    fun withoutPremiumNothingComesInAndNothingIsForgotten() = runTest {
        val watch = watch()
        val id = checkNotNull(sources.add(TREE))
        watch.watch(id, true)
        access.images[TREE] = listOf(FolderImage("content://new", "new", Long.MAX_VALUE))
        premium = false
        assertEquals(0, watch.check())
        assertEquals(setOf(id), list.folders.value.keys)
    }

    @Test
    fun aFolderTakenOffTheListIsNoLongerWatched() = runTest {
        val watch = watch()
        val id = checkNotNull(sources.add(TREE))
        watch.watch(id, true)
        sources.remove(id)
        assertEquals(0, watch.check())
        assertTrue(list.folders.value.isEmpty())
        assertTrue(!scheduled)
    }

    private companion object {
        const val TREE = "content://tree/screenshots"
    }
}
