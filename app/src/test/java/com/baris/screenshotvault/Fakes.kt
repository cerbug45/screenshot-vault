package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.CategoryCount
import com.baris.screenshotvault.core.database.TextToCategorize
import com.baris.screenshotvault.core.database.OcrCounts
import com.baris.screenshotvault.core.database.STORAGE_REFERENCE
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.data.image.ImageInfo
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.data.image.ImageTile
import com.baris.screenshotvault.data.image.StoredImage
import com.baris.screenshotvault.data.importing.ImportJournal
import com.baris.screenshotvault.data.ocr.OcrEngine
import com.baris.screenshotvault.data.ocr.OcrScheduler
import com.baris.screenshotvault.domain.model.ImportError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeDao : ScreenshotDao {
    val rows = MutableStateFlow<List<ScreenshotEntity>>(emptyList())
    var failInsert = false
    private var nextId = 1L

    override suspend fun insert(screenshot: ScreenshotEntity): Long {
        check(!failInsert) { "insert failed" }
        val id = nextId++
        rows.value += screenshot.copy(id = id)
        return id
    }

    override fun observeCount() = rows.map { it.size }
    override fun observeFavoriteCount() = rows.map { list -> list.count { it.isFavorite } }

    override fun observeAll(favoritesOnly: Boolean, newestFirst: Boolean, categoryId: Long): Flow<List<ScreenshotEntity>> =
        rows.map { list ->
            val filtered = list.filter { !favoritesOnly || it.isFavorite }
                .filter { categoryId == 0L || it.categoryId == categoryId }
                .sortedBy { it.id }
            if (newestFirst) filtered.reversed() else filtered
        }

    override fun observeById(id: Long) = rows.map { list -> list.find { it.id == id } }
    override suspend fun findById(id: Long) = rows.value.find { it.id == id }
    override suspend fun findDuplicate(uri: String, hash: String) =
        rows.value.find { it.uri == uri || it.contentHash == hash }
    override suspend fun allUris() = rows.value.map { it.uri }

    override suspend fun relink(id: Long, uri: String, storageType: String) =
        update(id) { it.copy(uri = uri, storageType = storageType) }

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
        update(id) { it.copy(extractedText = text, ocrStatus = "COMPLETED", ocrError = null, indexedAt = now) }
        return 1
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

    override fun observeOcrCounts() = rows.map { list ->
        OcrCounts(list.size, list.count { it.ocrStatus == "COMPLETED" }, list.count { it.ocrStatus == "FAILED" })
    }

    val categories = mutableMapOf<Long, String>()
    var automaticWrites = 0

    override suspend fun insertCategory(id: Long, key: String) {
        categories.putIfAbsent(id, key)
    }

    override fun observeUncategorized(limit: Int): Flow<List<TextToCategorize>> = rows.map { list ->
        list.filter { it.ocrStatus == "COMPLETED" && it.categoryId == null && !it.categoryIsManual }
            .take(limit).map { TextToCategorize(it.id, it.extractedText) }
    }

    override suspend fun setAutomaticCategory(id: Long, categoryId: Long) {
        automaticWrites++
        update(id) {
            if (it.categoryIsManual || it.ocrStatus != "COMPLETED") it else it.copy(categoryId = categoryId)
        }
    }

    override suspend fun writeCategory(id: Long, categoryId: Long?, manual: Boolean) =
        update(id) { it.copy(categoryId = categoryId, categoryIsManual = manual) }

    override fun observeCategoryCounts(): Flow<List<CategoryCount>> = rows.map { list ->
        list.mapNotNull { it.categoryId }.groupingBy { it }.eachCount().map { CategoryCount(it.key, it.value) }
    }

    private fun update(id: Long, change: (ScreenshotEntity) -> ScreenshotEntity) {
        rows.value = rows.value.map { if (it.id == id) change(it) else it }
    }
}

class FakeStore : ImageStore {
    val errors = mutableMapOf<String, ImportError>()
    val hashes = mutableMapOf<String, String>()
    val broken = mutableSetOf<String>()
    val discarded = mutableListOf<String>()

    override suspend fun inspect(uri: String): ImageInfo {
        errors[uri]?.let { throw ImageStoreException(it, uri) }
        return ImageInfo(uri.substringAfterLast('/'), "image/png", 10, 1, 1, 0, hashes[uri] ?: uri)
    }

    override suspend fun keep(uri: String, info: ImageInfo) = StoredImage(uri, STORAGE_REFERENCE)
    override suspend fun isDurable(uri: String, storageType: String) = uri !in broken
    override suspend fun discard(uri: String, storageType: String) { discarded += uri }
    override suspend fun removeOrphans(knownUris: Set<String>) = Unit
    override suspend fun forEachTile(uri: String, action: suspend (ImageTile) -> Unit) = Unit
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

    override suspend fun recognize(uri: String): String {
        calls += uri
        during(uri)
        failures[uri]?.let { throw it }
        return texts[uri].orEmpty()
    }
}

class FakeJournal(override var running: Boolean = false) : ImportJournal
