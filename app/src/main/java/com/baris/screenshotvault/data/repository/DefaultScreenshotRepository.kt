package com.baris.screenshotvault.data.repository

import com.baris.screenshotvault.core.database.SearchMeta
import com.baris.screenshotvault.core.text.Spelling
import com.baris.screenshotvault.domain.model.SearchFilters
import com.baris.screenshotvault.domain.model.SearchHit
import com.baris.screenshotvault.domain.model.SearchOutcome
import com.baris.screenshotvault.domain.model.SearchSort
import java.time.LocalDate
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import com.baris.screenshotvault.domain.model.MAX_TAG_NAME
import com.baris.screenshotvault.domain.model.ImageTag
import kotlinx.coroutines.Dispatchers
import com.baris.screenshotvault.data.image.StoredImage
import com.baris.screenshotvault.data.importing.isPreviewUri
import com.baris.screenshotvault.data.category.analyse
import com.baris.screenshotvault.core.category.TextJudge
import com.baris.screenshotvault.core.category.VisualMapper
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.core.database.STORAGE_COPY
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.core.text.NameBook
import com.baris.screenshotvault.core.text.Reading
import com.baris.screenshotvault.core.text.SearchNames
import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.core.text.SmartSearch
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
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** While analysis runs, open search results are worked out again this often at most. */
private const val SEARCH_REFRESH_MS = 500L

/** And lists this often. A touch of the user's own is shown at once unless something else has just changed. */
private const val LIST_REFRESH_MS = 300L

/** The database waits as well, so that a list of thousands is not read again for every image that has been analysed. */
private fun <T> Flow<T>.paced(): Flow<T> = transform {
    emit(it)
    delay(LIST_REFRESH_MS)
}

/** Shorter words are too easily another word. */
private const val MIN_CORRECTED = 4
private const val PREFIX = 2
private const val CORRECTION_TEXTS = 200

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
    private val names: SearchNames = SearchNames { NameBook.EMPTY },
    private val judge: TextJudge = TextJudge.Plain,
) : ScreenshotRepository {
    /** Ranking a large library must not hold up the screen. Tests that control time replace it. */
    internal var searchContext: CoroutineContext = Dispatchers.Default

    // Serialises check-then-write, so parallel imports cannot create duplicates or be cleaned up as orphans.
    private val writes = Mutex()

    override fun observe(favoritesOnly: Boolean, sort: SortOrder, category: CatalogCategory?): Flow<List<Screenshot>> =
        dao.observeAll(favoritesOnly, sort == SortOrder.NEWEST, category?.id ?: 0).paced().map { rows -> rows.map { it.toModel() } }
            .distinctUntilChanged()

    override fun observeRecent(limit: Int): Flow<List<Screenshot>> =
        dao.observeRecent(limit).paced().map { rows -> rows.map { it.toModel() } }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeByIds(ids: Flow<List<Long>>): Flow<List<Screenshot>> = ids.distinctUntilChanged().flatMapLatest { wanted ->
        if (wanted.isEmpty()) return@flatMapLatest flowOf(emptyList())
        // Older versions of SQLite take no more than 999 values in one question.
        combine(wanted.chunked(900).map(dao::observeByIds)) { parts -> parts.flatMap { it } }.paced().map { rows ->
            val found = rows.associateBy { it.id }
            wanted.mapNotNull { found[it]?.toModel() }
        }
    }.distinctUntilChanged()

    override fun observeTags(id: Long): Flow<List<ImageTag>> =
        dao.observeTags(id).map { it.oncePerName() }.distinctUntilChanged()

    /** Of a tag the user typed and an automatic one shown under the same name, only one is listed: the user's first. */
    private fun List<ImageTag>.oncePerName(): List<ImageTag> {
        val hidden = filter { it.customName != null }.flatMap { typed ->
            val keys = names.book().tagsNamed(typed.customName.orEmpty())
            (listOf(typed) + filter { it.key in keys }).sortedBy { it.isRemoved }.drop(1)
        }
        return this - hidden.toSet()
    }

    override suspend fun addTag(id: Long, name: String) {
        val clean = name.trim().replace(Regex("\\s+"), " ").take(MAX_TAG_NAME).trim()
        if (clean.isEmpty()) return
        // An automatic tag shown under this very name becomes the user's, instead of standing there twice.
        val keys = names.book().tagsNamed(clean)
        val shown = dao.imageTags(id).firstOrNull { it.key != null && it.key in keys }
        if (shown != null) dao.setTagState(id, shown.tagId, false) else dao.addUserTag(id, clean)
    }

    override suspend fun removeTag(id: Long, tagId: Long) {
        val tags = dao.imageTags(id)
        // An automatic tag hidden behind it goes as well, or the same word would come right back.
        val keys = tags.firstOrNull { it.tagId == tagId }?.customName?.let { names.book().tagsNamed(it) }.orEmpty()
        tags.filter { it.tagId == tagId || it.key in keys }.forEach { dao.setTagState(id, it.tagId, true) }
    }

    override suspend fun restoreTag(id: Long, tagId: Long) = dao.setTagState(id, tagId, false)

    override fun observeById(id: Long): Flow<Screenshot?> = dao.observeById(id).map { it?.toModel() }

    override fun search(query: String, limit: Int): Flow<List<Screenshot>> = ranked(query, SearchFilters(), today = null)
        .map { found -> load(found.ids.take(limit)) }
        .distinctUntilChanged()
        .flowOn(searchContext)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun find(text: String, filters: SearchFilters, limit: Int): Flow<SearchOutcome> {
        val today = LocalDate.now()
        if (text.isBlank()) {
            if (!filters.choose) return flowOf(SearchOutcome(emptyList(), 0))
            return dao.observeSearchMeta().map { images ->
                val chosen = filters.apply(images).sortedByDescending { it.dateAdded }.let { filters.sort(it) }
                SearchOutcome(load(chosen.take(limit).map { it.id }).map { SearchHit(it, emptyList(), null) }, chosen.size)
            }.distinctUntilChanged().flowOn(searchContext)
        }
        return ranked(text, filters, today).transformLatest { found ->
            // Only what finds nothing is taken for a slip, so a rare word is never "corrected" away.
            val corrected = if (found.ids.isEmpty()) correct(text) else null
            if (corrected == null) emit(found to null) else emitAll(ranked(corrected, filters, today).map { it to corrected })
        }.map { (found, corrected) ->
            val hits = load(found.ids.take(limit)).map { item ->
                val inText = item.id in found.textHits
                SearchHit(
                    item, SmartSearch.explain(found.readings, found.images.getValue(item.id), inText),
                    SearchText.snippet(item.text, found.readings.last().query.let { if (inText) it.tokens else it.rest }),
                )
            }
            SearchOutcome(hits, found.ids.size, corrected?.takeIf { hits.isNotEmpty() })
        }.distinctUntilChanged().flowOn(searchContext)
    }

    override suspend fun findIds(text: String, filters: SearchFilters): List<Long> = withContext(searchContext) {
        if (text.isNotBlank()) return@withContext ranked(text, filters, LocalDate.now()).first().ids
        filters.apply(dao.observeSearchMeta().first()).sortedByDescending { it.dateAdded }.let { filters.sort(it) }.map { it.id }
    }

    private class Ranked(val ids: List<Long>, val readings: List<Reading>, val images: Map<Long, SearchMeta>, val textHits: Set<Long>)

    private fun ranked(query: String, filters: SearchFilters, today: LocalDate?): Flow<Ranked> {
        val book = names.book()
        val match = SearchText.matchQuery(query, book.turkish) ?: return flowOf(Ranked(emptyList(), emptyList(), emptyMap(), emptySet()))
        // The app's own names are the second reading and what the image model can see the third, so each can only add to
        // what the ones before it find.
        val readings = listOf(
            SmartSearch.parse(query, today = today), SmartSearch.parse(query, book, today), SmartSearch.parse(query, names.wideBook(), today),
        ).distinct()
        val rests = readings.map { reading ->
            reading.rest.takeIf { reading.understood }?.let { SearchText.matchQuery(it.joinToString(" "), book.turkish) }
        }
        // One word alone is the whole query, which is looked for in the texts anyway.
        val conceptWords = readings.filter { it.words.size > 1 }.flatMap { it.conceptWords }.distinct()
        val textSearches = (listOf(match) + rests + conceptWords.map { SearchText.matchQuery(it.joinToString(" "), book.turkish) })
            .map { if (it == null) flowOf(emptyList<Long>()) else dao.searchIds(it) }
        return combine(combine(textSearches) { it.toList() }, dao.observeSearchMeta()) { hits, all ->
            val named = conceptWords.indices.associate { conceptWords[it] to hits[1 + readings.size + it].toHashSet() }
            val understood = readings.mapIndexed { index, reading ->
                Reading(reading, hits[index + 1], reading.conceptWords.map { named[it].orEmpty() })
            }
            val images = filters.apply(all)
            val byId = images.associateBy { it.id }
            val ranked = SmartSearch.rank(understood, images, hits[0].filter { it in byId })
            Ranked(filters.sort(ranked.map { byId.getValue(it) }).map { it.id }, understood, byId, hits[0].toHashSet())
        }
            // The queries wait as well: they are only repeated once this has moved on.
            .transform {
                emit(it)
                delay(SEARCH_REFRESH_MS)
            }
    }

    private fun SearchFilters.apply(images: List<SearchMeta>) = if (!choose) images else images.filter {
        (category == null || it.categoryId == category.id) && (format == null || it.contentFormat == format) &&
            (!favoritesOnly || it.isFavorite) && (period == null || SmartSearch.dayOf(it) in period) &&
            (document == null || it.docType == document.name) && (tags.isEmpty() || it.hasTags(tags))
    }

    private fun SearchMeta.hasTags(wanted: Set<String>): Boolean {
        val here = tagKeys?.split(' ').orEmpty().map(SearchFilters::tagKey) + tagNames?.lines().orEmpty()
        return wanted.all { it in here }
    }

    private fun SearchFilters.sort(images: List<SearchMeta>) = when (sort) {
        SearchSort.RELEVANCE -> images
        SearchSort.NEWEST -> images.sortedByDescending { SmartSearch.dayOf(it) }
        SearchSort.OLDEST -> images.sortedBy { SmartSearch.dayOf(it) }
        SearchSort.LARGEST -> images.sortedByDescending { it.fileSize }
    }

    private suspend fun load(ids: List<Long>): List<Screenshot> {
        val rows = if (ids.isEmpty()) emptyMap() else dao.findByIds(ids).associateBy { it.id }
        return ids.mapNotNull { rows[it]?.toModel() }
    }

    /**
     * [query] with each word that nothing answers to replaced by the closest one that stands in the library's texts or
     * is a name the app knows. Null if there is nothing to replace.
     */
    private suspend fun correct(query: String): String? {
        if (query.any { it in "\"“”„«»「」" }) return null
        val book = names.wideBook()
        val tokens = SearchText.tokenize(query)
        var changed = false
        val fixed = tokens.map { word ->
            if (word.length < MIN_CORRECTED || SmartSearch.parse(word, book, LocalDate.now()).understood) return@map word
            if (dao.searchIds(SearchText.matchQuery(word, book.turkish) ?: return@map word).first().isNotEmpty()) return@map word
            // Texts with words that begin the same are where the right spelling would be.
            val near = dao.searchIds("\"${word.take(PREFIX)}\"*").first().take(CORRECTION_TEXTS)
            val inTexts = if (near.isEmpty()) emptyList() else dao.findByIds(near).flatMap { SearchText.tokenize(it.extractedText).distinct() }
            val counted = (inTexts.filter { it.startsWith(word.take(PREFIX)) } + book.words).groupingBy { it }.eachCount()
            Spelling.nearest(word, counted)?.also { changed = true } ?: word
        }
        return if (changed) fixed.joinToString(" ") else null
    }

    override fun observeOcrProgress(): Flow<OcrProgress> =
        dao.observeOcrCounts().paced().map { OcrProgress(it.total, it.completed, it.failed) }.distinctUntilChanged()

    override suspend fun retryOcr(id: Long) {
        dao.retry(id)
        dao.retryVisual(id)
        ocr.schedule()
    }

    override suspend fun retryFailedOcr() {
        dao.retryAllFailed()
        dao.retryFailedVisual()
        ocr.schedule()
    }

    override suspend fun resumeOcr() {
        // The last text batch asks for picture analysis, so this starts both, also right after a backup is restored.
        if (dao.unfinishedCount() > 0 || dao.untriedVisualCount(VisualMapper.VERSION) > 0) ocr.schedule()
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
     * Adds the images of a backup, all of them or none. A record the library already has keeps its favorite mark, any
     * category the user chose and the user's tags; only what it lacks is filled in.
     *
     * Files are prepared first, outside any transaction. The database is then written in one transaction that does
     * no image work. After a failure the new files are removed; [removeOrphans] takes those a killed process left.
     * An image this device cannot read is counted and left out; any other failure ends the restore.
     *
     * [others] runs in the same transaction with the id each entry has now, or null for one that was left out.
     */
    suspend fun restoreAll(
        entries: List<RestoreEntry>,
        onPrepared: (Int) -> Unit = {},
        others: suspend (List<Long?>) -> Unit = {},
    ): RestoreReport = writes.withLock {
        withContext(NonCancellable) {
            val staged = ArrayList<Staged>()
            val ids = arrayOfNulls<Long>(entries.size)
            val added = ArrayList<StoredImage>()
            val replaced = ArrayList<StoredImage>()
            val hashes = HashSet<String>()
            var restored = 0
            var existing = 0
            var skipped = 0
            var albumsUnmatched = 0
            // By content, so that an image listed twice is one record.
            val wantAlbum = HashMap<String, String>()
            var committed = false
            try {
                dao.ensureCategories()
                for ((index, entry) in entries.withIndex()) {
                    val source = entry.extract()
                    try {
                        val info = store.inspect(source)
                        var stored: StoredImage? = null
                        // A backup can hold the same image twice: one file is enough.
                        if (hashes.add(info.contentHash)) {
                            val row = dao.findDuplicate(source, info.contentHash)
                            if (row == null || !store.isDurable(row.uri, row.storageType)) {
                                stored = store.keep(source, info).also { added += it }
                            }
                        }
                        staged += Staged(index, entry, source, info, stored)
                    } catch (e: ImageStoreException) {
                        if (e.error != ImportError.CORRUPT && e.error != ImportError.UNSUPPORTED_TYPE) throw e
                        skipped++
                    } finally {
                        entry.release()
                    }
                    onPrepared(index + 1)
                }
                dao.inTransaction {
                    for (item in staged) {
                        val saved = item.entry.details.copy(text = item.entry.text())
                        val albumId = saved.albumUri?.let { dao.albumId(it) }
                        val row = dao.findDuplicate(item.source, item.info.contentHash)
                        if (row == null) {
                            ids[item.index] = insertRestored(checkNotNull(item.stored), item.info, saved, albumId)
                            restored++
                        } else {
                            val stored = item.stored
                            if (stored != null) {
                                dao.relink(row.id, stored.uri, stored.storageType)
                                dao.retry(row.id)
                                if (row.uri != stored.uri) replaced += StoredImage(row.uri, row.storageType)
                            }
                            ids[item.index] = row.id
                            mergeRestored(row.id, saved, albumId)
                            existing++
                        }
                        if (saved.albumUri != null) wantAlbum[item.info.contentHash] = item.source
                    }
                    // Counted at the end: a later entry of the same image may have linked it.
                    albumsUnmatched = wantAlbum.count { (hash, source) ->
                        dao.findDuplicate(source, hash)?.sourceId == null
                    }
                    others(ids.toList())
                }
                committed = true
            } finally {
                // An old file goes only after the commit, a new one only if there was none.
                (if (committed) replaced else added).forEach {
                    runCatching { store.discard(it.uri, it.storageType) }
                }
            }
            RestoreReport(restored, existing, skipped, albumsUnmatched)
        }
    }

    private class Staged(val index: Int, val entry: RestoreEntry, val source: String, val info: ImageInfo, val stored: StoredImage?)

    private suspend fun insertRestored(stored: StoredImage, info: ImageInfo, saved: RestoredDetails, albumId: Long?): Long {
        val text = saved.text
        return dao.insertRestored(
            ScreenshotEntity(
                uri = stored.uri, sourceId = albumId, displayName = saved.displayName, mimeType = info.mimeType,
                fileSize = info.fileSize, width = info.width, height = info.height, dateAdded = saved.dateAdded,
                dateModified = saved.dateModified, indexedAt = null, extractedText = "",
                categoryId = saved.category?.id, categoryIsManual = saved.categoryIsManual,
                isFavorite = saved.favorite, ocrStatus = "PENDING", ocrError = null,
                contentHash = info.contentHash, storageType = stored.storageType,
                subcategoryId = saved.subcategory?.id, categoryConfidence = saved.confidence,
                classifierVersion = saved.classifierVersion, contentFormat = saved.format,
            ),
            // The caller queues recognition once, after the whole backup.
            text, text?.let { SearchText.indexBody(it) }, saved.tags,
        )
    }

    private suspend fun mergeRestored(id: Long, saved: RestoredDetails, albumId: Long?) {
        val text = saved.text
        dao.mergeRestored(
            id, saved.category?.id, saved.categoryIsManual, saved.subcategory?.id, saved.confidence,
            saved.classifierVersion, saved.format, albumId, text, text?.let { SearchText.indexBody(it) }, saved.tags,
        )
    }

    override fun observeCategoryCounts(): Flow<Map<CatalogCategory, Int>> = dao.observeCategoryCounts().paced()
        .map { rows -> rows.mapNotNull { row -> CatalogCategory.fromId(row.categoryId)?.let { it to row.count } }.toMap() }
        .distinctUntilChanged()

    override suspend fun setCategory(id: Long, category: CatalogCategory) {
        dao.ensureCategories()
        dao.writeCategory(id, category.id, manual = true)
        dao.readAgain(id)
    }

    override suspend fun setSubcategory(id: Long, category: CatalogCategory, subcategory: Subcategory?): Boolean {
        require(subcategory == null || subcategory.category == category)
        return (dao.writeManualSubcategory(id, category.id, subcategory?.id) > 0).also { if (it) dao.readAgain(id) }
    }

    override suspend fun recalculateCategory(id: Long) {
        val row = dao.findById(id) ?: return
        val result = if (row.ocrStatus == "COMPLETED") {
            withContext(Dispatchers.Default) {
                analyse(store, row, judge, imageOptional = true, labels = dao.visualResult(id)?.labels)
            }
        } else {
            null
        }
        dao.ensureCategories()
        dao.resetToAutomatic(id, row.extractedText, result)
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

    override suspend fun removePreviewImports() {
        // delete() only gives back a permission for a referenced file; it never deletes the file.
        dao.untouchedReferences().filter { isPreviewUri(it.uri) }.forEach { delete(it.id) }
    }

    private fun ScreenshotEntity.toModel() = Screenshot(
        id, uri, displayName, mimeType, fileSize, width, height, dateAdded, dateModified, isFavorite,
        ocrStatus = OcrStatus.entries.firstOrNull { it.name == ocrStatus } ?: OcrStatus.PENDING,
        ocrError = ocrError?.let { code -> OcrError.entries.firstOrNull { it.name == code } ?: OcrError.UNKNOWN },
        text = extractedText,
        category = CatalogCategory.fromId(categoryId),
        categoryIsManual = categoryIsManual,
        subcategory = Subcategory.fromId(subcategoryId),
        format = contentFormat,
        confidence = categoryConfidence,
    )
}
