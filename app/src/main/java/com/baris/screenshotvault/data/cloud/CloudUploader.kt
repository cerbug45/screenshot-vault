package com.baris.screenshotvault.data.cloud

import com.baris.screenshotvault.core.database.CloudDao
import com.baris.screenshotvault.core.database.CloudTaskEntity
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Gets an image ready for its way: a file of its own whose size is known for certain. */
interface CloudSource {
    /** Null if the image is gone from the app. Throws [CloudException] with [CloudError.IMAGE] if it cannot be read. */
    suspend fun prepare(id: Long, smaller: Boolean): Prepared?

    /** [done] removes what was made for this. */
    class Prepared(val file: LocalFile, val done: () -> Unit)
}

/** What came of a run. LATER: there is no connection, or a provider is busy. */
enum class CloudOutcome { DONE, LATER }

/**
 * Works through what is waiting, a few files at once. A file that is in its folder already, from another device or an earlier
 * installation, is recognised and not sent again. An image only counts as backed up once the provider has said what it has
 * and that is what was sent.
 */
class CloudUploader(
    private val dao: CloudDao,
    private val account: (String) -> CloudAccount?,
    private val client: (CloudAccount) -> CloudClient,
    private val source: CloudSource,
    private val onExpired: (String) -> Unit = {},
    /** Throws away the key an account is opened with, so that a new one is asked for. */
    private val renew: suspend (String) -> Unit = {},
    private val pause: suspend (Long) -> Unit = { delay(it) },
) {
    private class Folder(val id: String, files: List<RemoteFile>) {
        val byHash = files.filter { it.hash != null }.associateByTo(HashMap()) { it.hash }
        val bySize = files.associateByTo(HashMap()) { it.name.lowercase() to it.size }
        val names = files.mapTo(HashSet()) { it.name.lowercase() }
    }

    private val lock = Mutex()
    private val claiming = Mutex()
    private val folders = HashMap<Pair<String, String>, CompletableDeferred<Folder>>()

    /** Accounts whose key was refused and renewed in this run. */
    private val renewed = HashSet<String>()

    /** Accounts that take nothing more in this run. */
    private val closed = HashSet<String>()

    @Volatile
    private var isLater = false

    suspend fun run(smaller: Boolean, shouldStop: () -> Boolean = { false }, atOnce: Int = AT_ONCE): CloudOutcome {
        dao.recover()
        coroutineScope {
            repeat(atOnce) {
                launch {
                    while (!isLater && !shouldStop()) {
                        val task = claim() ?: break
                        try {
                            upload(task, smaller)
                        } catch (e: CancellationException) {
                            withContext(NonCancellable) { dao.setState(task.id, CloudTaskEntity.WAITING, null) }
                            throw e
                        }
                    }
                }
            }
        }
        return if (isLater) CloudOutcome.LATER else CloudOutcome.DONE
    }

    private suspend fun claim(): CloudTaskEntity? = claiming.withLock { next() }

    private suspend fun next(): CloudTaskEntity? {
        while (true) {
            val task = dao.next() ?: return null
            if (dao.claim(task.id) == 0) continue
            if (task.account !in closed) return task.copy(attempts = task.attempts + 1)
            dao.setState(task.id, CloudTaskEntity.FAILED, CloudError.SIGN_IN.name)
        }
    }

    private suspend fun upload(task: CloudTaskEntity, smaller: Boolean) {
        val known = account(task.account) ?: return dao.deleteTasks(task.account)
        if (known.isExpired) return fail(task, CloudError.SIGN_IN)
        val wasRenewed = claiming.withLock { task.account in renewed }
        try {
            val image = source.prepare(task.screenshotId, smaller) ?: return dao.deleteTask(task.id)
            try {
                dao.finish(task, send(client(known), task, image.file), System.currentTimeMillis())
            } finally {
                image.done()
            }
        } catch (e: CloudException) {
            when (e.error) {
                CloudError.OFFLINE -> {
                    if (task.attempts >= MOST_ATTEMPTS) return fail(task, CloudError.OFFLINE)
                    dao.setState(task.id, CloudTaskEntity.WAITING, null)
                    // A provider that says how long to wait is taken at its word; without that the connection is gone.
                    val wait = e.waitSeconds
                    if (wait != null && wait <= LONGEST_WAIT) pause(wait * 1_000) else isLater = true
                }
                CloudError.SIGN_IN -> {
                    // A key can end early. Only if a new one is refused as well does the user have to sign in again.
                    if (!wasRenewed) {
                        claiming.withLock { if (renewed.add(task.account)) renew(task.account) }
                        return dao.setState(task.id, CloudTaskEntity.WAITING, null)
                    }
                    // The same would happen to every other image for this account.
                    onExpired(task.account)
                    claiming.withLock { closed += task.account }
                    fail(task, e.error)
                }
                else -> fail(task, e.error)
            }
        }
    }

    private suspend fun fail(task: CloudTaskEntity, error: CloudError) = dao.setState(task.id, CloudTaskEntity.FAILED, error.name)

    /** The provider's name for the file, new or found. */
    private suspend fun send(client: CloudClient, task: CloudTaskEntity, file: LocalFile): String {
        val folder = folder(client, task)
        val hash = file.open().use(client::hash)
        val name = lock.withLock {
            (if (hash != null) folder.byHash[hash] else folder.bySize[file.name.lowercase() to file.size])?.let { return it.id }
            CloudNames.free(file.name, folder.names).also { folder.names += it.lowercase() }
        }
        val stored = client.upload(folder.id, LocalFile(name, file.mimeType, file.size, file.modified, file.open))
        if ((stored.size >= 0 && stored.size != file.size) || (hash != null && stored.hash != null && stored.hash != hash)) {
            throw CloudException(CloudError.REFUSED, "Not what was sent")
        }
        lock.withLock {
            if (hash != null) folder.byHash[hash] = stored
            folder.bySize[name.lowercase() to file.size] = stored
        }
        return stored.id
    }

    /** Made and looked through once in a run, by whoever needs it first. */
    private suspend fun folder(client: CloudClient, task: CloudTaskEntity): Folder {
        val key = task.account to task.folder
        var isMine = false
        val open = lock.withLock { folders.getOrPut(key) { isMine = true; CompletableDeferred() } }
        if (!isMine) return open.await()
        try {
            val id = client.folder(CloudNames.clean(task.folder))
            open.complete(Folder(id, client.files(id)))
        } catch (e: Throwable) {
            lock.withLock { folders -= key }
            // Those who wait for it find out for themselves on their next try.
            open.completeExceptionally(e as? CloudException ?: CloudException(CloudError.OFFLINE, cause = e, waitSeconds = 1))
            throw e
        }
        return open.await()
    }

    private companion object {
        const val AT_ONCE = 3
        const val MOST_ATTEMPTS = 6
        const val LONGEST_WAIT = 60L
    }
}
