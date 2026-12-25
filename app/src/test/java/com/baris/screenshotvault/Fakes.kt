package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.STORAGE_REFERENCE
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.data.image.ImageInfo
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.data.image.StoredImage
import com.baris.screenshotvault.data.importing.ImportJournal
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

    override fun observeAll(favoritesOnly: Boolean, newestFirst: Boolean): Flow<List<ScreenshotEntity>> =
        rows.map { list ->
            val filtered = list.filter { !favoritesOnly || it.isFavorite }.sortedBy { it.id }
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
}

class FakeJournal(override var running: Boolean = false) : ImportJournal
