package com.baris.screenshotvault

import com.baris.screenshotvault.domain.model.ImageTag
import com.baris.screenshotvault.core.database.CategoryCount
import com.baris.screenshotvault.core.database.OcrCounts
import com.baris.screenshotvault.core.database.STORAGE_REFERENCE
import com.baris.screenshotvault.core.database.QueuedImage
import com.baris.screenshotvault.core.database.IdUri
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.core.database.TagOnImage
import com.baris.screenshotvault.core.database.SearchMeta
import com.baris.screenshotvault.core.database.VisualCounts
import com.baris.screenshotvault.core.database.VisualResult
import com.baris.screenshotvault.core.database.SeenLabels
import com.baris.screenshotvault.core.database.FiledRow
import com.baris.screenshotvault.core.database.TagEntity
import com.baris.screenshotvault.core.database.ScreenshotTagEntity
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.TagKind
import com.baris.screenshotvault.domain.model.TagSource
import com.baris.screenshotvault.data.image.ImageInfo
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.data.image.Detail
import com.baris.screenshotvault.data.image.ImageTile
import com.baris.screenshotvault.data.image.StoredImage
import com.baris.screenshotvault.core.database.ImportBatchEntity
import com.baris.screenshotvault.core.database.ImportCounts
import com.baris.screenshotvault.core.database.ImportDao
import com.baris.screenshotvault.core.database.ImportFailure
import com.baris.screenshotvault.core.database.ImportItemEntity
import com.baris.screenshotvault.core.database.SourceEntity
import com.baris.screenshotvault.data.image.Prepared
import com.baris.screenshotvault.data.importing.FolderAccess
import com.baris.screenshotvault.data.importing.FolderImage
import com.baris.screenshotvault.data.importing.ImportProcessor
import com.baris.screenshotvault.data.importing.ImportScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import com.baris.screenshotvault.data.ocr.OcrEngine
import com.baris.screenshotvault.data.ocr.OcrScheduler
import com.baris.screenshotvault.domain.model.ImportError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeDao : ScreenshotDao {
    // Visual analysis is covered against the real database; here it is simply absent.
    override suspend fun visualQueue(version: Int, maxAttempts: Int, limit: Int) = emptyList<Long>()

    /** How many images have not been looked at, as far as a test is concerned. */
    var untriedVisual = 0
    override suspend fun untriedVisualCount(version: Int) = untriedVisual

    /** What the user asked to have looked at again: one image, or null for all that failed. */
    val visualRetries = mutableListOf<Long?>()
    override suspend fun retryVisual(id: Long) { visualRetries += id }
    override suspend fun retryFailedVisual() { visualRetries += null }
    override suspend fun claimVisual(id: Long, version: Int) = Unit
    override suspend fun releaseVisual(id: Long) = Unit
    override suspend fun failVisual(id: Long) = Unit
    override suspend fun deferVisual(id: Long) = Unit
    override suspend fun resumeDeferredVisual() = Unit
    override suspend fun recoverInterruptedVisual(maxAttempts: Int) = Unit
    override suspend fun forgetVisual(id: Long) = Unit
    override suspend fun visualResult(id: Long): VisualResult? = null
    override suspend fun finishVisual(id: Long, version: Int, subcategoryId: Long?, confidence: Float?) = Unit
    override suspend fun deleteVisualTags(screenshotId: Long) = Unit
    override fun observeVisualCounts(version: Int) = rows.map { VisualCounts(it.size, 0, 0) }
    override fun searchIds(match: String) = search(match, Int.MAX_VALUE).map { found -> found.map { it.id } }
    override fun observeSearchMeta() = rows.map { list ->
        list.map {
            SearchMeta(it.id, it.categoryId, it.subcategoryId, it.categoryIsManual, it.contentFormat, it.dateAdded, null, null)
        }
    }
    override suspend fun findByIds(ids: List<Long>) = rows.value.filter { it.id in ids }

    val rows = MutableStateFlow<List<ScreenshotEntity>>(emptyList())
    var failInsert = false
    private var nextId = 1L

    override suspend fun insert(screenshot: ScreenshotEntity): Long {
        check(!failInsert) { "insert failed" }
        val id = nextId++
        rows.value += screenshot.copy(id = id)
        return id
    }

    /** Set by [FakeImportDao]; both stand for tables of one database. */
    var queue: FakeImportDao? = null

    override suspend fun completeImportItem(itemId: Long) {
        queue?.complete(itemId)
    }

    override suspend fun importItemStatus(itemId: Long) = queue?.items?.value?.find { it.id == itemId }?.status
    override suspend fun queuedUses(uri: String) =
        queue?.items?.value?.count { it.sourceUri == uri && it.status in NEEDED } ?: 0

    override suspend fun setSource(id: Long, sourceId: Long?) = update(id) { it.copy(sourceId = sourceId) }

    override fun observeCount() = rows.map { it.size }
    override fun observeFavoriteCount() = rows.map { list -> list.count { it.isFavorite } }

    override fun observeAll(favoritesOnly: Boolean, newestFirst: Boolean, categoryId: Long): Flow<List<ScreenshotEntity>> =
        rows.map { list ->
            val filtered = list.filter { !favoritesOnly || it.isFavorite }
                .filter { categoryId == 0L || it.categoryId == categoryId }
                .sortedBy { it.id }
            if (newestFirst) filtered.reversed() else filtered
        }

    override fun observeRecent(limit: Int) = observeAll(favoritesOnly = false, newestFirst = true, categoryId = 0).map { it.take(limit) }

    override fun observeByIds(ids: List<Long>) = rows.map { list -> list.filter { it.id in ids } }

    override suspend fun setVisualLabels(id: Long, labels: String) = Unit
    override suspend fun outdatedLabels(version: Int, limit: Int) = emptyList<SeenLabels>()

    private fun ScreenshotEntity.filed(chars: Int) = FiledRow(id, displayName, extractedText.take(chars), categoryId, subcategoryId)

    override fun observeFiledByHand(chars: Int, limit: Int) = rows.map { list ->
        list.filter { it.categoryIsManual && it.categoryId != null }.sortedByDescending { it.id }.take(limit).map { it.filed(chars) }
    }

    override suspend fun filedAutomatically(after: Long, chars: Int, version: Int, limit: Int) = rows.value
        .filter { it.id > after && !it.categoryIsManual && it.ocrStatus == "COMPLETED" && it.classifierVersion >= version }
        .sortedBy { it.id }.take(limit).map { it.filed(chars) }

    override suspend fun forgetDocument(id: Long) = Unit

    override suspend fun readAgain(id: Long) = Unit

    override fun observeById(id: Long) = rows.map { list -> list.find { it.id == id } }
    override suspend fun findById(id: Long) = rows.value.find { it.id == id }
    override suspend fun findDuplicate(uri: String, hash: String) =
        rows.value.find { it.uri == uri || it.contentHash == hash }
    override suspend fun allUris() = rows.value.map { it.uri }

    override suspend fun untouchedReferences() = rows.value
        .filter { it.storageType == "REFERENCE" && !it.isFavorite && !it.categoryIsManual }
        .map { IdUri(it.id, it.uri) }

    override suspend fun relinkRow(id: Long, uri: String, storageType: String) =
        update(id) { it.copy(uri = uri, storageType = storageType, classifierVersion = 0) }

    override suspend fun setFavorite(id: Long, favorite: Boolean) = update(id) { it.copy(isFavorite = favorite) }

    override suspend fun deleteById(id: Long) {
        rows.value = rows.value.filterNot { it.id == id }
    }

    /** Stands in for the FTS table. Real matching and ranking are tested on a device. */
    val index = MutableStateFlow<Map<Long, String>>(emptyMap())

    override suspend fun nextPendingId() =
        rows.value.filter { it.ocrStatus == "PENDING" }.maxByOrNull { it.id }?.id

    override suspend fun unfinishedCount() = rows.value.count { it.ocrStatus in listOf("PENDING", "PROCESSING") }

    override suspend fun claim(id: Long): Int {
        if (findById(id)?.ocrStatus != "PENDING") return 0
        update(id) { it.copy(ocrStatus = "PROCESSING", ocrAttempts = it.ocrAttempts + 1) }
        return 1
    }

    override suspend fun release(id: Long) =
        update(id) { it.copy(ocrStatus = "PENDING", ocrAttempts = it.ocrAttempts - 1) }

    override suspend fun recoverInterrupted(maxAttempts: Int) {
        rows.value = rows.value.map {
            if (it.ocrStatus != "PROCESSING") it
            else if (it.ocrAttempts >= maxAttempts) it.copy(ocrStatus = "FAILED", ocrError = "UNKNOWN")
            else it.copy(ocrStatus = "PENDING")
        }
    }

    override suspend fun markFailed(id: Long, error: String) =
        update(id) { it.copy(ocrStatus = "FAILED", ocrError = error) }

    override suspend fun retry(id: Long) =
        update(id) { if (it.ocrStatus == "FAILED") it.copy(ocrStatus = "PENDING", ocrError = null, ocrAttempts = 0) else it }

    override suspend fun retryAllFailed() {
        rows.value.map { it.id }.forEach { retry(it) }
    }

    override suspend fun markCompleted(id: Long, text: String, now: Long): Int {
        if (findById(id) == null) return 0
        update(id) {
            it.copy(
                extractedText = text, ocrStatus = "COMPLETED", ocrError = null, indexedAt = now,
                classifierVersion = if (it.extractedText == text) it.classifierVersion else 0,
            )
        }
        return 1
    }

    override suspend fun readAgain(uris: List<String>) = readAgain { it.ocrStatus == "COMPLETED" && it.uri in uris }
    override suspend fun readAllAgain() = readAgain { it.ocrStatus == "COMPLETED" || it.ocrStatus == "FAILED" }

    private fun readAgain(which: (ScreenshotEntity) -> Boolean) {
        rows.value = rows.value.map { if (which(it)) it.copy(ocrStatus = "PENDING", ocrError = null, ocrAttempts = 0) else it }
    }

    override suspend fun insertIndex(id: Long, body: String) {
        index.value += id to body
    }

    override suspend fun deleteIndex(id: Long) {
        index.value -= id
    }

    override fun search(match: String, limit: Int): Flow<List<ScreenshotEntity>> {
        val word = match.trim('*').trim('"')
        return rows.map { list ->
            list.filter { it.ocrStatus == "COMPLETED" && index.value[it.id].orEmpty().contains(word) }.take(limit)
        }
    }

    override suspend fun ocrCounts() = observeOcrCounts().first()
    override suspend fun visualCounts(version: Int) = observeVisualCounts(version).first()
    override fun observeOcrCounts() = rows.map { list ->
        OcrCounts(list.size, list.count { it.ocrStatus == "COMPLETED" }, list.count { it.ocrStatus == "FAILED" })
    }

    val categories = mutableMapOf<Long, String>()
    var automaticWrites = 0

    override suspend fun insertCategory(id: Long, key: String) {
        categories.putIfAbsent(id, key)
    }

    private fun queued(list: List<ScreenshotEntity>, version: Int) =
        list.filter { it.ocrStatus == "COMPLETED" && it.classifierVersion < version }.map { it.id }.sortedDescending()

    override fun observeUnclassified(version: Int): Flow<List<QueuedImage>> = rows.map { list ->
        val byId = list.associateBy { it.id }
        queued(list, version).map { QueuedImage(it, byId.getValue(it).uri) }
    }

    override suspend fun unclassified(version: Int): List<Long> = queued(rows.value, version)

    override suspend fun writeAutomaticResult(id: Long, categoryId: Long?, subcategoryId: Long?, confidence: Float?) {
        if (rows.value.none { it.id == id && !it.categoryIsManual }) return
        automaticWrites++
        update(id) { it.copy(categoryId = categoryId, subcategoryId = subcategoryId, categoryConfidence = confidence) }
    }

    override suspend fun setClassifierVersion(id: Long, version: Int) = update(id) { it.copy(classifierVersion = version) }

    private val tags = mutableListOf<TagEntity>()
    private val links = mutableListOf<ScreenshotTagEntity>()

    override suspend fun deleteAutomaticTags(screenshotId: Long) {
        links.removeAll { it.screenshotId == screenshotId && it.source == TagSource.AUTO && !it.isRemoved }
    }

    override suspend fun setAutomaticCategory(id: Long, categoryId: Long) {
        automaticWrites++
        update(id) {
            if (it.categoryIsManual || it.ocrStatus != "COMPLETED") it else it.withCategory(categoryId)
        }
    }

    override suspend fun writeCategory(id: Long, categoryId: Long?, manual: Boolean) = update(id) {
        val changed = it.withCategory(categoryId).copy(categoryIsManual = manual)
        if (manual) changed.copy(categoryConfidence = null) else changed
    }

    override suspend fun writeManualSubcategory(id: Long, categoryId: Long, subcategoryId: Long?): Int {
        if (rows.value.none { it.id == id && it.categoryId == categoryId }) return 0
        update(id) { it.copy(subcategoryId = subcategoryId, categoryIsManual = true, categoryConfidence = null) }
        return 1
    }

    override suspend fun writeAutomaticSubcategory(id: Long, categoryId: Long, subcategoryId: Long): Int {
        val row = rows.value.firstOrNull { it.id == id && it.categoryId == categoryId } ?: return 0
        if (row.categoryIsManual || row.ocrStatus != "COMPLETED") return 0
        update(id) { it.copy(subcategoryId = subcategoryId) }
        return 1
    }

    private fun ScreenshotEntity.withCategory(id: Long?) =
        if (categoryId == id) this else copy(categoryId = id, subcategoryId = null, categoryConfidence = null)

    // No JVM test restores a backup; BackupV3Test does that against the real database.
    override suspend fun tagsOf(screenshotId: Long): List<TagOnImage> =
        links.filter { it.screenshotId == screenshotId }.map { link ->
            val tag = tags.first { it.id == link.tagId }
            TagOnImage(tag.key, tag.customName, tag.kind, link.source, link.confidence, link.isRemoved)
        }
    override fun observeTags(screenshotId: Long): Flow<List<ImageTag>> = rows.map { imageTags(screenshotId) }

    override suspend fun imageTags(screenshotId: Long): List<ImageTag> =
        links.filter { it.screenshotId == screenshotId }.sortedBy { it.tagId }.map { link ->
            val tag = tags.first { it.id == link.tagId }
            ImageTag(tag.id, tag.key, tag.customName, link.source, link.isRemoved)
        }

    override suspend fun setTagState(screenshotId: Long, tagId: Long, isRemoved: Boolean) {
        links.replaceAll {
            if (it.screenshotId == screenshotId && it.tagId == tagId) {
                it.copy(source = TagSource.USER, confidence = null, isRemoved = isRemoved)
            } else {
                it
            }
        }
    }

    override suspend fun albumUri(id: Long): String? = null
    override suspend fun albumId(treeUri: String): Long? = null
    override suspend fun builtInTagId(key: String): Long? = tags.firstOrNull { it.key == key }?.id
    override suspend fun customTagId(name: String, kind: TagKind): Long? =
        tags.firstOrNull { it.key == null && it.customName == name && it.kind == kind }?.id

    override suspend fun insertTag(tag: TagEntity): Long {
        val id = tags.size + 1L
        tags += tag.copy(id = id)
        return id
    }

    override suspend fun insertTagLink(link: ScreenshotTagEntity): Long {
        if (links.any { it.screenshotId == link.screenshotId && it.tagId == link.tagId }) return -1
        links += link
        return links.size.toLong()
    }

    override suspend fun applyUserDecision(
        screenshotId: Long, tagId: Long, source: TagSource, confidence: Float?, isRemoved: Boolean,
    ) {
        links.replaceAll {
            if (it.screenshotId == screenshotId && it.tagId == tagId && it.source == TagSource.AUTO && !it.isRemoved) {
                it.copy(source = source, confidence = confidence, isRemoved = isRemoved)
            } else {
                it
            }
        }
    }

    override suspend fun restoreManualCategory(id: Long, categoryId: Long, subcategoryId: Long?, version: Int): Unit =
        error("not used")
    override suspend fun restoreAutomaticCategory(
        id: Long, categoryId: Long, subcategoryId: Long?, confidence: Float?, version: Int,
    ): Unit = error("not used")
    override suspend fun fillContentFormat(id: Long, format: ContentFormat) = update(id) {
        if (it.contentFormat == ContentFormat.UNKNOWN) it.copy(contentFormat = format) else it
    }

    override fun observeCategoryCounts(): Flow<List<CategoryCount>> = rows.map { list ->
        list.mapNotNull { it.categoryId }.groupingBy { it }.eachCount().map { CategoryCount(it.key, it.value) }
    }

    private fun update(id: Long, change: (ScreenshotEntity) -> ScreenshotEntity) {
        rows.value = rows.value.map { if (it.id == id) change(it) else it }
    }
}

class FakeStore : ImageStore {
    /** Images that cannot be read for now. */
    val unavailable = mutableSetOf<String>()
    val exifReads = mutableListOf<String>()

    override suspend fun hasCameraExif(uri: String): Boolean {
        exifReads += uri
        if (uri in unavailable) throw ImageStoreException(ImportError.INACCESSIBLE, uri)
        return false
    }

    val errors = mutableMapOf<String, ImportError>()
    val hashes = mutableMapOf<String, String>()
    val broken = mutableSetOf<String>()
    val discarded = mutableListOf<String>()

    override suspend fun inspect(uri: String): ImageInfo {
        errors[uri]?.let { throw ImageStoreException(it, uri) }
        return ImageInfo(uri.substringAfterLast('/'), "image/png", 10, 1, 1, 0, hashes[uri] ?: uri)
    }

    override suspend fun keep(uri: String, info: ImageInfo) = StoredImage(uri, STORAGE_REFERENCE)

    /** URIs for which no lasting grant is given, so a copy is staged. */
    val ungrantable = mutableSetOf<String>()
    val unpreparable = mutableMapOf<String, ImportError>()
    val staged = mutableSetOf<String>()

    override suspend fun prepare(uri: String): Prepared {
        unpreparable[uri]?.let { throw ImageStoreException(it, uri) }
        val copy = if (uri in ungrantable) "file:///staging/${uri.substringAfterLast('/')}".also { staged += it } else null
        return Prepared(copy, uri.substringAfterLast('/'))
    }

    override suspend fun deleteStaged(uri: String) { staged -= uri }
    override suspend fun hasStaged(uri: String) = uri in staged
    override suspend fun removeStaged(knownUris: Set<String>) { staged.retainAll(knownUris) }
    override suspend fun isDurable(uri: String, storageType: String) = uri !in broken
    override suspend fun discard(uri: String, storageType: String) { discarded += uri }
    override suspend fun removeOrphans(knownUris: Set<String>) = Unit
    override suspend fun forEachTile(uri: String, detail: Detail, action: suspend (ImageTile) -> Unit) = Unit
}

class FakeScheduler : OcrScheduler {
    var scheduled = 0
    override fun schedule() { scheduled++ }
}

class FakeEngine : OcrEngine {
    /** What the image at each URI "says"; anything else has no text. */
    val texts = mutableMapOf<String, String>()
    val failures = mutableMapOf<String, Throwable>()
    val calls = mutableListOf<String>()
    var during: suspend (String) -> Unit = {}
    var releases = 0

    var rests = 0

    var worthRereading = emptyList<String>()
    override fun takeWorthRereading() = worthRereading.also { worthRereading = emptyList() }

    override fun release() { releases++ }

    override fun rest() { rests++ }

    /** Runs after the whole image has been read, before the result is returned. */
    var afterRead: suspend (String) -> Unit = {}

    override suspend fun recognize(uri: String, onRead: (String) -> Unit): String {
        calls += uri
        during(uri)
        failures[uri]?.let { throw it }
        val text = texts[uri].orEmpty()
        onRead(text)
        afterRead(uri)
        return text
    }
}

private val OPEN = setOf("PREPARING", "PENDING", "PROCESSING")
private val NEEDED = OPEN + "FAILED"
private fun ImportItemEntity.canRetry() = status == "FAILED" && error !in setOf("UNSUPPORTED_TYPE", "CORRUPT")
private val SETTLED = setOf("IMPORTED", "DUPLICATE", "CANCELLED")

class FakeImportDao(private val screenshots: FakeDao) : ImportDao {
    val batches = MutableStateFlow<List<ImportBatchEntity>>(emptyList())
    val items = MutableStateFlow<List<ImportItemEntity>>(emptyList())
    val sources = MutableStateFlow<List<SourceEntity>>(emptyList())
    private var nextBatch = 1L
    private var nextItem = 1L
    private var nextSource = 1L

    init {
        screenshots.queue = this
    }

    private fun change(predicate: (ImportItemEntity) -> Boolean, to: (ImportItemEntity) -> ImportItemEntity) {
        items.value = items.value.map { if (predicate(it)) to(it) else it }
    }

    private fun changeBatch(predicate: (ImportBatchEntity) -> Boolean, state: String) {
        batches.value = batches.value.map { if (predicate(it)) it.copy(state = state) else it }
    }

    private fun stateOf(item: ImportItemEntity) = batches.value.first { it.id == item.batchId }.state

    fun complete(id: Long) = change({ it.id == id }) { it.copy(status = "IMPORTED", error = null) }

    override suspend fun insertBatch(batch: ImportBatchEntity): Long {
        val id = nextBatch++
        batches.value += batch.copy(id = id)
        return id
    }

    override suspend fun insertItems(items: List<ImportItemEntity>) {
        this.items.value += items.map { it.copy(id = nextItem++) }
    }

    override suspend fun batch(id: Long) = batches.value.find { it.id == id }
    override suspend fun item(id: Long) = items.value.find { it.id == id }
    override suspend fun preparingItems() = items.value.filter { it.status == "PREPARING" && stateOf(it) == "PREPARING" }

    override suspend fun markPrepared(id: Long, stagedUri: String?, name: String?): Int {
        if (item(id)?.status != "PREPARING") return 0
        change({ it.id == id }) { it.copy(status = "PENDING", stagedUri = stagedUri, displayName = name, error = null) }
        return 1
    }

    override suspend fun failPreparation(id: Long, error: String) =
        change({ it.id == id && it.status == "PREPARING" }) { it.copy(status = "FAILED", error = error) }

    override suspend fun activatePrepared() = changeBatch(
        { batch -> batch.state == "PREPARING" && items.value.none { it.batchId == batch.id && it.status == "PREPARING" } },
        "ACTIVE",
    )

    override suspend fun nextItem() = items.value.filter { it.status == "PENDING" && stateOf(it) == "ACTIVE" }
        .minWithOrNull(compareBy({ it.attempts }, { it.id }))

    override suspend fun claim(id: Long): Int {
        if (item(id)?.status != "PENDING") return 0
        change({ it.id == id }) { it.copy(status = "PROCESSING", attempts = it.attempts + 1) }
        return 1
    }

    override suspend fun release(id: Long) =
        change({ it.id == id && it.status == "PROCESSING" }) { it.copy(status = "PENDING", attempts = it.attempts - 1) }

    override suspend fun recoverInterrupted(maxAttempts: Int) = change({ it.status == "PROCESSING" }) {
        if (it.attempts >= maxAttempts) it.copy(status = "FAILED", error = "UNKNOWN") else it.copy(status = "PENDING")
    }

    override suspend fun markDuplicate(id: Long) =
        change({ it.id == id && it.status == "PROCESSING" }) { it.copy(status = "DUPLICATE", error = null) }

    override suspend fun markFailed(id: Long, error: String, maxAttempts: Int) =
        change({ it.id == id && it.status == "PROCESSING" }) {
            it.copy(status = if (it.attempts >= maxAttempts) "FAILED" else "PENDING", error = error)
        }

    override suspend fun deleteItem(id: Long) {
        items.value = items.value.filterNot { it.id == id }
    }

    override suspend fun pause(id: Long) =
        changeBatch({ it.id == id && (it.state == "ACTIVE" || it.state == "PREPARING") }, "PAUSED")
    override suspend fun resumePausedPreparation() = changeBatch(
        { batch -> batch.state == "PAUSED" && items.value.any { it.batchId == batch.id && it.status == "PREPARING" } },
        "PREPARING",
    )
    override suspend fun resumePausedProcessing() = changeBatch({ it.state == "PAUSED" }, "ACTIVE")

    override suspend fun finishBatches() = changeBatch(
        { batch -> batch.state == "ACTIVE" && items.value.none { it.batchId == batch.id && it.status in OPEN } },
        "DONE",
    )

    private val live = setOf("PREPARING", "ACTIVE", "PAUSED")

    override suspend fun cancelItems() =
        change({ it.status in OPEN && stateOf(it) in live }) { it.copy(status = "CANCELLED") }

    override suspend fun cancelBatches() = changeBatch({ it.state in live }, "CANCELLED")

    override suspend fun reopenFailedBatches() {
        val failed = items.value.filter { it.canRetry() }.map { it.batchId }.toSet()
        changeBatch({ it.id in failed }, "PREPARING")
    }

    override suspend fun reopenFailedItems() =
        change({ it.canRetry() }) { it.copy(status = "PREPARING", attempts = 0, error = null) }

    override suspend fun settledItems() = items.value.filter { it.status in SETTLED }
    override suspend fun stagedInUse() = items.value.filter { it.status in NEEDED }.mapNotNull { it.stagedUri }

    override suspend fun finishedItems() = items.value.filter { stateOf(it) in setOf("DONE", "CANCELLED") }

    override suspend fun deleteFinishedBatches() {
        val gone = batches.value.filter { it.state == "DONE" || it.state == "CANCELLED" }.map { it.id }.toSet()
        items.value = items.value.filterNot { it.batchId in gone }
        batches.value = batches.value.filterNot { it.id in gone }
    }

    override suspend fun screenshotsWithUri(uri: String) = screenshots.rows.value.count { it.uri == uri }

    override suspend fun itemsNeeding(uri: String, exceptId: Long) =
        items.value.count { it.sourceUri == uri && it.id != exceptId && it.status in NEEDED }

    override suspend fun openCount() = items.value.count { it.status in OPEN }

    override suspend fun runningCount() =
        items.value.count { it.status in OPEN && stateOf(it) in setOf("PREPARING", "ACTIVE") }

    override fun observeCounts(): Flow<ImportCounts> = combine(batches, items) { allBatches, all ->
        val states = allBatches.associate { it.id to it.state }
        ImportCounts(
            total = all.size,
            imported = all.count { it.status == "IMPORTED" },
            duplicates = all.count { it.status == "DUPLICATE" },
            failed = all.count { it.status == "FAILED" },
            cancelled = all.count { it.status == "CANCELLED" },
            retryable = all.count { it.canRetry() },
            open = all.count { it.status in OPEN },
            processing = all.count { it.status == "PROCESSING" },
            preparing = all.count { it.status == "PREPARING" && states[it.batchId] == "PREPARING" },
            paused = all.count { it.status in OPEN && states[it.batchId] == "PAUSED" },
        )
    }

    override fun observeFailures(limit: Int) = items.map { all ->
        all.filter { it.status == "FAILED" }.take(limit).map { ImportFailure(it.displayName, it.error) }
    }

    override suspend fun insertSource(source: SourceEntity): Long {
        if (sources.value.any { it.treeUri == source.treeUri }) return -1
        val id = nextSource++
        sources.value += source.copy(id = id)
        return id
    }

    override suspend fun sourceByUri(treeUri: String) = sources.value.find { it.treeUri == treeUri }
    override suspend fun source(id: Long) = sources.value.find { it.id == id }
    override fun observeSources() = sources.map { all -> all.filter { it.accessState != "HIDDEN" } }
    override suspend fun hiddenSources() = sources.value.filter { it.accessState == "HIDDEN" }

    override suspend fun setSourceState(id: Long, state: String) {
        sources.value = sources.value.map { if (it.id == id) it.copy(accessState = state) else it }
    }

    override suspend fun deleteSource(id: Long) {
        sources.value = sources.value.filterNot { it.id == id }
    }

    override suspend fun usesUnder(prefix: String) =
        screenshots.rows.value.count { it.uri.startsWith(prefix) } +
            items.value.count { it.sourceUri.startsWith(prefix) && it.status in NEEDED }
}

class FakeFolderAccess : FolderAccess {
    val granted = mutableSetOf<String>()

    override fun takeAccess(treeUri: String) = granted.add(treeUri) || treeUri in granted
    override fun releaseAccess(treeUri: String) { granted -= treeUri }
    override fun hasAccess(treeUri: String) = treeUri in granted
    override suspend fun name(treeUri: String) = treeUri.substringAfterLast('/')
    val images = mutableMapOf<String, List<FolderImage>>()
    override suspend fun images(treeUri: String, includeSubfolders: Boolean) = images[treeUri].orEmpty()
}

/** Runs the queue at once, as the worker would. */
class FakeImportScheduler(private val scope: CoroutineScope, private val processor: ImportProcessor) : ImportScheduler {
    override fun schedule() {
        scope.launch {
            processor.prepare()
            while (processor.run(20)) Unit
        }
    }

    override fun resume() = schedule()
    override fun cancel() = Unit
}
