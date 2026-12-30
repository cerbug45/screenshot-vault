package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.CloudCopyEntity
import com.baris.screenshotvault.core.database.CloudCounts
import com.baris.screenshotvault.core.database.CloudDao
import com.baris.screenshotvault.core.database.CloudFile
import com.baris.screenshotvault.core.database.CloudState
import com.baris.screenshotvault.core.database.CloudTaskEntity
import com.baris.screenshotvault.data.cloud.CloudAccount
import com.baris.screenshotvault.data.cloud.CloudClient
import com.baris.screenshotvault.data.cloud.CloudError
import com.baris.screenshotvault.data.cloud.CloudException
import com.baris.screenshotvault.data.cloud.CloudNames
import com.baris.screenshotvault.data.cloud.CloudOutcome
import com.baris.screenshotvault.data.cloud.CloudProvider
import com.baris.screenshotvault.data.cloud.CloudSource
import com.baris.screenshotvault.data.cloud.CloudUploader
import com.baris.screenshotvault.data.cloud.LocalFile
import com.baris.screenshotvault.data.cloud.RemoteFile
import com.baris.screenshotvault.data.cloud.readAccounts
import com.baris.screenshotvault.data.cloud.writeAccounts
import java.io.InputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudUploaderTest {
    private class Dao : CloudDao {
        val tasks = java.util.TreeMap<Long, CloudTaskEntity>()
        val copies = mutableListOf<CloudCopyEntity>()
        private var last = 0L

        override suspend fun insertTask(task: CloudTaskEntity): Long {
            if (tasks.values.any { it.screenshotId == task.screenshotId && it.account == task.account && it.folder == task.folder }) return -1
            return (++last).also { tasks[it] = task.copy(id = it) }
        }
        override suspend fun copies(id: Long, account: String, folder: String) = copies.count { it.screenshotId == id && it.account == account && it.folder == folder }
        override suspend fun again(id: Long, account: String, folder: String): Int {
            val task = tasks.values.firstOrNull { it.screenshotId == id && it.account == account && it.folder == folder && it.state == CloudTaskEntity.FAILED } ?: return 0
            tasks[task.id] = task.copy(state = CloudTaskEntity.WAITING, attempts = 0, error = null)
            return 1
        }
        override suspend fun next() = tasks.values.firstOrNull { it.state == CloudTaskEntity.WAITING }
        override suspend fun claim(id: Long): Int {
            val task = tasks[id]?.takeIf { it.state == CloudTaskEntity.WAITING } ?: return 0
            tasks[id] = task.copy(state = CloudTaskEntity.RUNNING, attempts = task.attempts + 1)
            return 1
        }
        override suspend fun recover() = tasks.replaceAll { _, it -> if (it.state == CloudTaskEntity.RUNNING) it.copy(state = CloudTaskEntity.WAITING) else it }
        override suspend fun setState(id: Long, state: String, error: String?) { tasks.computeIfPresent(id) { _, it -> it.copy(state = state, error = error) } }
        override suspend fun retryFailed() = Unit
        override suspend fun deleteTask(id: Long) { tasks.remove(id) }
        override suspend fun deleteTasks(account: String) { tasks.values.removeAll { it.account == account } }
        override suspend fun deleteAllTasks() = tasks.clear()
        override suspend fun insertCopy(copy: CloudCopyEntity) { copies += copy }
        override suspend fun forgetCopies(account: String) = Unit
        override fun observeCounts(): Flow<CloudCounts> = flowOf()
        override fun observeLastError(): Flow<String?> = flowOf()
        override fun observeStates(): Flow<List<CloudState>> = flowOf()
        override fun observeCopied(): Flow<List<Long>> = flowOf()
        override suspend fun missing(account: String) = emptyList<Long>()
        override suspend fun withTag(tag: Long) = emptyList<Long>()
        override suspend fun ids(onlyFavorites: Boolean, category: Long) = emptyList<Long>()
        override suspend fun file(id: Long): CloudFile? = null
    }

    /** A cloud that keeps its files in memory. [fails] can throw for each upload. */
    private class Cloud(private val hasHashes: Boolean = true, val fails: (Int) -> Unit = {}) : CloudClient {
        val folders = mutableMapOf<String, MutableList<RemoteFile>>()
        var made = 0
        var sent = 0
        var isShort = false

        override suspend fun who() = "me" to "me"
        override suspend fun folder(name: String): String {
            made++
            yield()
            folders.getOrPut(name) { mutableListOf() }
            return name
        }
        override suspend fun files(folder: String) = folders.getValue(folder).toList()
        override suspend fun upload(folder: String, file: LocalFile): RemoteFile {
            fails(++sent)
            yield()
            val content = file.open().use { it.readBytes() }
            check(folders.getValue(folder).none { it.name.equals(file.name, ignoreCase = true) }) { "Written over" }
            return RemoteFile("$folder/${file.name}", file.name, content.size.toLong() - (if (isShort) 1 else 0), if (hasHashes) hash(content.inputStream()) else null)
                .also { folders.getValue(folder) += it }
        }
        override fun hash(input: InputStream) = if (hasHashes) input.readBytes().contentHashCode().toString() else null
    }

    private val dao = Dao()
    private val account = CloudAccount(CloudProvider.DROPBOX, "1", "me")
    private val images = mutableMapOf<Long, Pair<String, String>>()
    private var open = 0
    private val expired = mutableListOf<String>()
    private val renewed = mutableListOf<String>()
    private val pauses = mutableListOf<Long>()
    private val source = object : CloudSource {
        override suspend fun prepare(id: Long, smaller: Boolean): CloudSource.Prepared? {
            val (name, content) = images[id] ?: return null
            if (content == "broken") throw CloudException(CloudError.IMAGE)
            open++
            return CloudSource.Prepared(LocalFile(name, "image/png", content.length.toLong()) { content.byteInputStream() }) { open-- }
        }
    }

    private fun image(id: Long, name: String, content: String, folder: String = "Yemek") = runBlocking {
        images[id] = name to content
        dao.enqueue(listOf(id), account.key, folder)
    }

    private fun run(cloud: Cloud, account: CloudAccount? = this.account) = runBlocking {
        CloudUploader(dao, { account }, { cloud }, source, { expired += it }, { renewed += it }, { pauses += it }).run(smaller = false)
    }

    @Test
    fun everyImageArrivesInItsFolder() {
        repeat(20) { image(it + 1L, "$it.png", "content $it", if (it % 2 == 0) "Yemek" else "Fişler") }
        val cloud = Cloud()
        assertEquals(CloudOutcome.DONE, run(cloud))
        assertEquals(listOf(10, 10), listOf("Yemek", "Fişler").map { cloud.folders.getValue(it).size })
        // Three at once, but each folder is only made and read once.
        assertEquals(2, cloud.made)
        assertTrue(dao.tasks.isEmpty())
        assertEquals(20, dao.copies.size)
        assertEquals(0, open)
        assertEquals(0, runBlocking { dao.enqueue(images.keys.filter { it % 2 == 1L }, account.key, "Yemek") })
    }

    @Test
    fun whatIsThereAlreadyIsNotSentAgain() {
        val cloud = Cloud()
        cloud.folders["Yemek"] = mutableListOf(RemoteFile("old", "other name.png", 5, cloud.hash("pizza".byteInputStream())))
        image(1, "a.png", "pizza")
        run(cloud)
        assertEquals(0, cloud.sent)
        assertEquals("old", dao.copies.single().remoteId)
    }

    @Test
    fun withoutChecksumsNameAndSizeDecide() {
        val cloud = Cloud(hasHashes = false)
        cloud.folders["Yemek"] = mutableListOf(RemoteFile("old", "A.png", 5))
        image(1, "a.png", "pizza")
        image(2, "a.png", "a longer one")
        run(cloud)
        assertEquals(1, cloud.sent)
        assertEquals(listOf("A.png", "a (2).png"), cloud.folders.getValue("Yemek").map { it.name })
    }

    @Test
    fun filesOfOneNameGetNumbers() {
        image(1, "a.png", "one")
        image(2, "A.png", "two")
        image(3, "a.png", "three")
        val cloud = Cloud()
        run(cloud)
        assertEquals(setOf("a.png", "a (2).png", "a (3).png"), cloud.folders.getValue("Yemek").map { it.name.lowercase() }.toSet())
    }

    @Test
    fun whatArrivesIncompleteDoesNotCount() {
        image(1, "a.png", "pizza")
        run(Cloud(hasHashes = false).apply { isShort = true })
        assertTrue(dao.copies.isEmpty())
        assertEquals(CloudError.REFUSED.name, dao.tasks.values.single().error)
        assertEquals(0, open)
    }

    @Test
    fun oneBrokenImageDoesNotStopTheOthers() {
        image(1, "a.png", "broken")
        image(2, "b.png", "pizza")
        assertEquals(CloudOutcome.DONE, run(Cloud()))
        assertEquals(CloudError.IMAGE.name, dao.tasks.values.single().error)
        assertEquals(2L, dao.copies.single().screenshotId)
    }

    @Test
    fun withoutAConnectionEverythingWaits() {
        repeat(5) { image(it + 1L, "$it.png", "content $it") }
        assertEquals(CloudOutcome.LATER, run(Cloud { throw CloudException(CloudError.OFFLINE) }))
        assertEquals(5, dao.tasks.values.count { it.state == CloudTaskEntity.WAITING })
    }

    @Test
    fun aBusyProviderIsGivenTheTimeItAsksFor() {
        image(1, "a.png", "pizza")
        assertEquals(CloudOutcome.DONE, run(Cloud { if (it == 1) throw CloudException(CloudError.OFFLINE, waitSeconds = 4) }))
        assertEquals(listOf(4_000L), pauses)
        assertEquals(1, dao.copies.size)
    }

    @Test
    fun aKeyThatEndsEarlyIsRenewedOnce() {
        repeat(6) { image(it + 1L, "$it.png", "content $it") }
        assertEquals(CloudOutcome.DONE, run(Cloud { if (renewed.isEmpty()) throw CloudException(CloudError.SIGN_IN) }))
        assertEquals(listOf(account.key), renewed)
        assertTrue(expired.isEmpty())
        assertEquals(6, dao.copies.size)
    }

    @Test
    fun anAccountThatIsClosedIsAskedNoMoreThanNeeded() {
        repeat(30) { image(it + 1L, "$it.png", "content $it") }
        val cloud = Cloud { throw CloudException(CloudError.SIGN_IN) }
        assertEquals(CloudOutcome.DONE, run(cloud))
        assertTrue(expired.isNotEmpty() && expired.all { it == account.key })
        assertTrue("${cloud.sent}", cloud.sent <= 6)
        assertEquals(30, dao.tasks.values.count { it.error == CloudError.SIGN_IN.name })
    }

    @Test
    fun imagesAndAccountsThatAreGoneAreForgotten() {
        image(1, "a.png", "pizza")
        images.clear()
        run(Cloud())
        assertTrue(dao.tasks.isEmpty() && dao.copies.isEmpty())
        image(2, "a.png", "pizza")
        run(Cloud(), account = null)
        assertTrue(dao.tasks.isEmpty() && dao.copies.isEmpty())
    }

    @Test
    fun namesAreCleaned() {
        assertEquals("a b c", CloudNames.clean(" a/b:c. "))
        assertEquals("Screenshot Vault", CloudNames.clean("///"))
        assertEquals("Yaz tatili 2026", CloudNames.clean("Yaz  tatili 2026"))
        assertEquals(100, CloudNames.clean("x".repeat(300)).length)
        assertEquals("a (3).png", CloudNames.free("a.png", setOf("a.png", "a (2).png")))
        assertEquals("noend (2)", CloudNames.free("noend", setOf("noend")))
    }

    @Test
    fun accountsSurviveBeingStored() {
        val accounts = listOf(account.copy(token = "t", isAutomatic = true), CloudAccount(CloudProvider.WEBDAV, "me@x", "me · x", "{}", "https://x", isExpired = true))
        assertEquals(accounts, readAccounts(writeAccounts(accounts)))
        assertTrue(readAccounts("nonsense").isEmpty())
        // The key must not show up in a log by accident.
        assertTrue("t1" !in account.copy(token = "t1").toString())
    }
}
