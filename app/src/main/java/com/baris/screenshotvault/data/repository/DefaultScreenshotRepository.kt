package com.baris.screenshotvault.data.repository

import kotlinx.coroutines.Dispatchers
import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.domain.model.Category
import com.baris.screenshotvault.core.database.STORAGE_COPY
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.data.image.ImageInfo
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.data.ocr.OcrScheduler
import com.baris.screenshotvault.domain.model.ImportError
import com.baris.screenshotvault.domain.model.ImportResult
import com.baris.screenshotvault.domain.model.OcrError
import com.baris.screenshotvault.domain.model.OcrProgress
import com.baris.screenshotvault.domain.model.OcrStatus
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.SortOrder
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class QueuedImage(
    val itemId: Long,
    val uri: String,
    val displayName: String?,
    val sourceId: Long?,
    val repairOnly: Boolean,
)

@Singleton
class DefaultScreenshotRepository @Inject constructor(
    private val dao: ScreenshotDao,
    private val store: ImageStore,
    private val ocr: OcrScheduler,
) : ScreenshotRepository {
    // Serialises check-then-write, so parallel imports cannot create duplicates or be cleaned up as orphans.
    private val writes = Mutex()

    override fun observe(favoritesOnly: Boolean, sort: SortOrder, category: Category?): Flow<List<Screenshot>> =
        dao.observeAll(favoritesOnly, sort == SortOrder.NEWEST, category?.id ?: 0).map { rows -> rows.map { it.toModel() } }
            .distinctUntilChanged()

    override fun observeById(id: Long): Flow<Screenshot?> = dao.observeById(id).map { it?.toModel() }

    override fun search(query: String, limit: Int): Flow<List<Screenshot>> {
        val match = SearchText.matchQuery(query) ?: return flowOf(emptyList())
        return dao.search(match, limit).map { rows -> rows.map { it.toModel() } }.distinctUntilChanged()
    }

    override fun observeOcrProgress(): Flow<OcrProgress> =
        dao.observeOcrCounts().map { OcrProgress(it.total, it.completed, it.failed) }.distinctUntilChanged()

    override suspend fun retryOcr(id: Long) {
        dao.retry(id)
        ocr.schedule()
    }

    override suspend fun retryFailedOcr() {
        dao.retryAllFailed()
        ocr.schedule()
    }

    override suspend fun resumeOcr() {
        if (dao.unfinishedCount() > 0) ocr.schedule()
    }

    override suspend fun importImage(uri: String): ImportResult = add(uri, null)

    /** An item of the import queue. Text recognition is scheduled once, when the queue is done. */
    suspend fun importQueued(request: QueuedImage): ImportResult = add(request.uri, request)

    private suspend fun add(uri: String, queued: QueuedImage?): ImportResult = try {
        val info = store.inspect(uri).let { info -> queued?.displayName?.let { info.copy(displayName = it) } ?: info }
        writes.withLock {
            // Storing the file and writing its row must not be split by cancellation.
            withContext(NonCancellable) {
                if (queued != null && dao.importItemStatus(queued.itemId) != "PROCESSING") {
                    return@withContext ImportResult.Cancelled
                }
                val existing = dao.findDuplicate(uri, info.contentHash)
                if (existing != null) {
                    // Re-selecting an image whose access was lost repairs the record. Favorite, category and text stay.
                    if (!store.isDurable(existing.uri, existing.storageType)) {
                        val stored = store.keep(uri, info)
                        dao.relink(existing.id, stored.uri, stored.storageType)
                        if (queued?.sourceId != null) dao.setSource(existing.id, queued.sourceId)
                        if (existing.uri != stored.uri) store.discard(existing.uri, existing.storageType)
                        // It may have failed only because the file was out of reach.
                        dao.retry(existing.id)
                        if (queued == null) ocr.schedule()
                    }
                    ImportResult.Duplicate
                } else if (queued?.repairOnly == true) {
                    ImportResult.Skipped
                } else {
                    val stored = store.keep(uri, info)
                    try {
                        val entity = ScreenshotEntity(
                            uri = stored.uri, sourceId = queued?.sourceId, displayName = info.displayName,
                            mimeType = info.mimeType, fileSize = info.fileSize, width = info.width,
                            height = info.height, dateAdded = System.currentTimeMillis(),
                            dateModified = info.dateModified, indexedAt = null, extractedText = "",
                            categoryId = null, categoryIsManual = false, isFavorite = false,
                            ocrStatus = "PENDING", ocrError = null, contentHash = info.contentHash,
                            storageType = stored.storageType,
                        )
                        if (queued == null) dao.insert(entity) else dao.insertImported(entity, queued.itemId)
                    } catch (e: Exception) {
                        store.discard(stored.uri, stored.storageType)
                        throw e
                    }
                    if (queued == null) ocr.schedule()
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

    /**
     * Adds an image from a backup with what was known about it. [source] is a temporary file, which is copied.
     * Returns false if the library already has this image. That record keeps its favorite mark and any category the
     * user chose; only what it lacks is filled in: a manual category, recognised text and access to the file.
     */
    suspend fun restore(source: String, saved: RestoredDetails): Boolean {
        val info = store.inspect(source)
        return writes.withLock {
            withContext(NonCancellable) {
                dao.ensureCategories()
                val existing = dao.findDuplicate(source, info.contentHash)
                if (existing != null) {
                    fillMissing(existing, source, info, saved)
                    return@withContext false
                }
                val stored = store.keep(source, info)
                val id = try {
                    dao.insert(
                        ScreenshotEntity(
                            uri = stored.uri, sourceId = null, displayName = saved.displayName,
                            mimeType = info.mimeType, fileSize = info.fileSize, width = info.width,
                            height = info.height, dateAdded = saved.dateAdded,
                            dateModified = saved.dateModified, indexedAt = null, extractedText = "",
                            categoryId = saved.manualCategory?.id, categoryIsManual = saved.manualCategory != null,
                            isFavorite = saved.favorite, ocrStatus = "PENDING", ocrError = null,
                            contentHash = info.contentHash, storageType = stored.storageType,
                        ),
                    )
                } catch (e: Exception) {
                    store.discard(stored.uri, stored.storageType)
                    throw e
                }
                val text = saved.text
                // The caller queues recognition once, after the whole backup.
                if (text != null) dao.saveText(id, text, SearchText.indexBody(text), System.currentTimeMillis())
                true
            }
        }
    }

    private suspend fun fillMissing(row: ScreenshotEntity, source: String, info: ImageInfo, saved: RestoredDetails) {
        if (!store.isDurable(row.uri, row.storageType)) {
            val stored = store.keep(source, info)
            dao.relink(row.id, stored.uri, stored.storageType)
            if (row.uri != stored.uri) store.discard(row.uri, row.storageType)
            dao.retry(row.id)
        }
        val category = saved.manualCategory
        if (!row.categoryIsManual && category != null) dao.writeCategory(row.id, category.id, manual = true)
        val text = saved.text
        if (row.ocrStatus != "COMPLETED" && text != null) {
            dao.saveText(row.id, text, SearchText.indexBody(text), System.currentTimeMillis())
        }
    }

    override fun observeCategoryCounts(): Flow<Map<Category, Int>> = dao.observeCategoryCounts()
        .map { rows -> rows.mapNotNull { row -> Category.fromId(row.categoryId)?.let { it to row.count } }.toMap() }
        .distinctUntilChanged()

    override suspend fun setCategory(id: Long, category: Category) {
        dao.ensureCategories()
        dao.writeCategory(id, category.id, manual = true)
    }

    override suspend fun recalculateCategory(id: Long) {
        val row = dao.findById(id) ?: return
        val category = if (row.ocrStatus == "COMPLETED") {
            withContext(Dispatchers.Default) { CategoryClassifier.classify(row.extractedText) }
        } else {
            null
        }
        dao.ensureCategories()
        dao.writeCategory(id, category?.id, manual = false)
    }

    override suspend fun setFavorite(id: Long, favorite: Boolean) = dao.setFavorite(id, favorite)

    override suspend fun delete(id: Long) = writes.withLock {
        withContext(NonCancellable) {
            val row = dao.findById(id) ?: return@withContext
            dao.deleteWithIndex(id)
            // A queued item may still need the grant for this very file.
            if (row.storageType == STORAGE_COPY || dao.queuedUses(row.uri) == 0) store.discard(row.uri, row.storageType)
        }
    }

    override suspend fun removeOrphans() = writes.withLock {
        store.removeOrphans(dao.allUris().toSet())
    }

    private fun ScreenshotEntity.toModel() = Screenshot(
        id, uri, displayName, mimeType, fileSize, width, height, dateAdded, dateModified, isFavorite,
        ocrStatus = OcrStatus.entries.firstOrNull { it.name == ocrStatus } ?: OcrStatus.PENDING,
        ocrError = ocrError?.let { code -> OcrError.entries.firstOrNull { it.name == code } ?: OcrError.UNKNOWN },
        text = extractedText,
        category = Category.fromId(categoryId),
        categoryIsManual = categoryIsManual,
    )
}
