package com.baris.screenshotvault.data.vision

import com.baris.screenshotvault.core.database.StoredRow
import com.baris.screenshotvault.core.vision.GrayImage
import com.baris.screenshotvault.core.vision.Prints
import com.baris.screenshotvault.core.vision.SimilarGroup
import com.baris.screenshotvault.core.vision.Similarity
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Finds copies, crops and lookalikes. Whether one image really is a piece of another is only looked at once. */
@Singleton
class SimilarFinder @Inject constructor(private val store: ImageStore) {
    private val lock = Mutex()
    private val checked = HashMap<Pair<Long, Long>, Boolean>()

    suspend fun find(rows: List<StoredRow>, dispatcher: CoroutineDispatcher = Dispatchers.Default): List<SimilarGroup> =
        withContext(dispatcher) {
            lock.withLock {
                val items = rows.filter { it.hash != null }.map { Similarity.Item(it) }
                val uris = rows.associate { it.id to it.uri }
                val previews = object : LinkedHashMap<Long, GrayImage?>(64, 0.75f, true) {
                    override fun removeEldestEntry(eldest: Map.Entry<Long, GrayImage?>) = size > PREVIEWS
                }
                suspend fun preview(id: Long): GrayImage? = previews.getOrPut(id) {
                    try {
                        store.preview(uris.getValue(id))?.let(::GrayImage)
                    } catch (_: ImageStoreException) {
                        null
                    }
                }
                val candidates = Similarity.cropCandidates(items).sortedBy { it.distance }.take(MOST_CHECKS)
                // Sorted by the larger image, so that it is not opened again for each piece.
                candidates.sortedBy { it.large }.forEach { candidate ->
                    ensureActive()
                    val pair = candidate.large to candidate.small
                    if (pair in checked) return@forEach
                    val large = preview(candidate.large) ?: return@forEach
                    val small = preview(candidate.small) ?: return@forEach
                    checked[pair] = Prints.contains(large, small, Prints.PARTS[candidate.part])
                }
                Similarity.groups(items, checked.filterValues { it }.keys)
            }
        }

    private companion object {
        const val PREVIEWS = 48
        const val MOST_CHECKS = 600
    }
}
