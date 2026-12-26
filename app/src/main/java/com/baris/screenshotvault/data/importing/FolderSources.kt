package com.baris.screenshotvault.data.importing

import com.baris.screenshotvault.core.database.ImportDao
import com.baris.screenshotvault.core.database.SourceEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class FolderImage(val uri: String, val name: String, val modified: Long)

/** The platform side of picked folders. */
interface FolderAccess {
    /** False if the system will not keep the permission; the folder can then only be used now. */
    fun takeAccess(treeUri: String): Boolean
    fun releaseAccess(treeUri: String)
    fun hasAccess(treeUri: String): Boolean
    suspend fun name(treeUri: String): String

    /** Supported images, newest first. Throws if the folder cannot be read. */
    suspend fun images(treeUri: String, includeSubfolders: Boolean): List<FolderImage>
}

/** The folders the user has picked, which the app shows as albums. */
@Singleton
class FolderSources @Inject constructor(private val dao: ImportDao, private val access: FolderAccess) {
    private val lock = Mutex()

    fun observe(): Flow<List<SourceEntity>> = dao.observeSources()

    /** Null if lasting access was refused; files are then copied while they can still be read. */
    suspend fun add(treeUri: String): Long? = lock.withLock {
        if (!access.takeAccess(treeUri)) return@withLock null
        dao.insertSource(SourceEntity(treeUri = treeUri, type = "FOLDER", lastScannedAt = null, accessState = "OK"))
        val source = dao.sourceByUri(treeUri) ?: return@withLock null
        dao.setSourceState(source.id, "OK")
        source.id
    }

    /** Takes the folder off the list. Its permission stays for as long as anything is opened through it. */
    suspend fun remove(id: Long) = lock.withLock {
        val source = dao.source(id) ?: return@withLock
        dao.setSourceState(id, "HIDDEN")
        releaseIfUnused(source)
    }

    suspend fun releaseUnused() = lock.withLock { dao.hiddenSources().forEach { releaseIfUnused(it) } }

    private suspend fun releaseIfUnused(source: SourceEntity) {
        if (dao.usesUnder("${source.treeUri}/document/") > 0) return
        access.releaseAccess(source.treeUri)
        dao.deleteSource(source.id)
    }
}
