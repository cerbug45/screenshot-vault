package com.baris.screenshotvault.data.repository

import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.domain.model.ImportError
import com.baris.screenshotvault.domain.model.ImportResult
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class DefaultScreenshotRepository @Inject constructor(
    private val dao: ScreenshotDao,
    private val store: ImageStore,
) : ScreenshotRepository {
    // Serialises check-then-write, so parallel imports cannot create duplicates or be cleaned up as orphans.
    private val writes = Mutex()

    override fun observe(favoritesOnly: Boolean, sort: SortOrder): Flow<List<Screenshot>> =
        dao.observeAll(favoritesOnly, sort == SortOrder.NEWEST).map { rows -> rows.map { it.toModel() } }

    override fun observeById(id: Long): Flow<Screenshot?> = dao.observeById(id).map { it?.toModel() }

    override suspend fun importImage(uri: String): ImportResult = try {
        val info = store.inspect(uri)
        writes.withLock {
            // Storing the file and writing its row must not be split by cancellation.
            withContext(NonCancellable) {
                val existing = dao.findDuplicate(uri, info.contentHash)
                if (existing != null) {
                    // Re-selecting an image whose access was lost repairs the record.
                    if (!store.isDurable(existing.uri, existing.storageType)) {
                        val stored = store.keep(uri, info)
                        dao.relink(existing.id, stored.uri, stored.storageType)
                        if (existing.uri != stored.uri) store.discard(existing.uri, existing.storageType)
                    }
                    ImportResult.Duplicate
                } else {
                    val stored = store.keep(uri, info)
                    try {
                        dao.insert(
                            ScreenshotEntity(
                                uri = stored.uri, sourceId = null, displayName = info.displayName,
                                mimeType = info.mimeType, fileSize = info.fileSize, width = info.width,
                                height = info.height, dateAdded = System.currentTimeMillis(),
                                dateModified = info.dateModified, indexedAt = null, extractedText = "",
                                categoryId = null, categoryIsManual = false, isFavorite = false,
                                ocrStatus = "PENDING", ocrError = null, contentHash = info.contentHash,
                                storageType = stored.storageType,
                            ),
                        )
                    } catch (e: Exception) {
                        store.discard(stored.uri, stored.storageType)
                        throw e
                    }
                    ImportResult.Imported
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: ImageStoreException) {
        ImportResult.Failed(e.error, e.displayName)
    } catch (e: Exception) {
        ImportResult.Failed(ImportError.UNKNOWN, null)
    }

    override suspend fun setFavorite(id: Long, favorite: Boolean) = dao.setFavorite(id, favorite)

    override suspend fun delete(id: Long) = writes.withLock {
        withContext(NonCancellable) {
            val row = dao.findById(id) ?: return@withContext
            dao.deleteById(id)
            store.discard(row.uri, row.storageType)
        }
    }

    override suspend fun removeOrphans() = writes.withLock {
        store.removeOrphans(dao.allUris().toSet())
    }

    private fun ScreenshotEntity.toModel() = Screenshot(
        id, uri, displayName, mimeType, fileSize, width, height, dateAdded, dateModified, isFavorite,
    )
}
