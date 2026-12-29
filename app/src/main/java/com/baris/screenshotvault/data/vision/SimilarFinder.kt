package com.baris.screenshotvault.data.vision

import android.content.Context
import com.baris.screenshotvault.core.database.StoredRow
import com.baris.screenshotvault.core.vision.GrayImage
import com.baris.screenshotvault.core.vision.Likeness
import com.baris.screenshotvault.core.vision.Prints
import com.baris.screenshotvault.core.vision.SimilarGroup
import com.baris.screenshotvault.core.vision.Similarity
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Keeps what comparing the images has brought, so that the app does not start over each time. Nothing in it is needed for good. */
class ComparisonFiles(private val folder: File) {
    @Inject constructor(@ApplicationContext context: Context) : this(File(context.filesDir, "comparison"))

    private val pairs get() = File(folder, "pairs.txt")
    private val groups get() = File(folder, "groups.txt")

    /** Whether one image is a piece of another, for each pair that was looked at. */
    fun readPairs(): Map<Pair<Long, Long>, Boolean> = lines(pairs).mapNotNull { line ->
        val parts = line.split(' ')
        val large = parts.getOrNull(0)?.toLongOrNull()
        val small = parts.getOrNull(1)?.toLongOrNull()
        if (large == null || small == null) null else (large to small) to (parts.getOrNull(2) == "1")
    }.toMap()

    fun addPairs(found: Map<Pair<Long, Long>, Boolean>) = write {
        if (pairs.length() > MOST_BYTES) pairs.delete()
        pairs.appendText(found.entries.joinToString("") { (pair, isPiece) -> "${pair.first} ${pair.second} ${if (isPiece) 1 else 0}\n" })
    }

    /** The groups that were found for the library in the state [stamp] names. */
    fun readGroups(stamp: String, rows: Map<Long, StoredRow>): List<SimilarGroup>? {
        val lines = lines(groups)
        if (lines.firstOrNull() != stamp) return null
        return lines.drop(1).map { line ->
            val (ids, likeness) = line.split('|').takeIf { it.size == 2 } ?: return null
            SimilarGroup(
                ids.split(',').map { rows[it.toLongOrNull()] ?: return null },
                likeness.split(',').map { Likeness.entries.getOrNull(it.toIntOrNull() ?: -1) ?: return null },
            )
        }
    }

    fun writeGroups(stamp: String, found: List<SimilarGroup>) = write {
        groups.writeText((listOf(stamp) + found.map { group -> group.images.joinToString(",") { "${it.id}" } + "|" + group.likeness.joinToString(",") { "${it.ordinal}" } }).joinToString("\n"))
    }

    private fun lines(file: File): List<String> = try {
        if (file.exists()) file.readLines().filter { it.isNotEmpty() } else emptyList()
    } catch (_: IOException) {
        emptyList()
    }

    private fun write(action: () -> Unit) {
        try {
            folder.mkdirs()
            action()
        } catch (_: IOException) {
            // It is then worked out again.
        }
    }

    private companion object {
        const val MOST_BYTES = 2_000_000L
    }
}

/** Finds copies, crops and lookalikes. Whether one image really is a piece of another is only looked at once. */
@Singleton
class SimilarFinder @Inject constructor(private val store: ImageStore, private val files: ComparisonFiles) {
    private val lock = Mutex()
    private var checked: MutableMap<Pair<Long, Long>, Boolean>? = null
    private var last: Pair<String, List<SimilarGroup>>? = null

    private fun checked() = checked ?: files.readPairs().toMutableMap().also { checked = it }

    /** What can be said without opening an image. */
    suspend fun known(rows: List<StoredRow>, dispatcher: CoroutineDispatcher = Dispatchers.Default): List<SimilarGroup> = withContext(dispatcher) {
        lock.withLock {
            val pieces = checked().filterValues { it }.keys
            val stamp = stamp(rows, pieces.size)
            last?.takeIf { it.first == stamp }?.let { return@withLock it.second }
            val found = files.readGroups(stamp, rows.associateBy { it.id })
                ?: Similarity.groups(items(rows), pieces.toSet()).also { files.writeGroups(stamp, it) }
            last = stamp to found
            found
        }
    }

    /**
     * Opens up to [most] pairs of images that have not been looked at yet, to see whether one is a piece of the other. True
     * if there are more.
     */
    suspend fun look(rows: List<StoredRow>, most: Int = ONE_LOOK, dispatcher: CoroutineDispatcher = Dispatchers.Default): Boolean = withContext(dispatcher) {
        lock.withLock {
            val checked = checked()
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
            val open = Similarity.cropCandidates(items(rows)).sortedBy { it.distance }.take(MOST_CHECKS).filter { (it.large to it.small) !in checked }
            val found = mutableMapOf<Pair<Long, Long>, Boolean>()
            // Sorted by the larger image, so that it is not opened again for each piece.
            open.take(most).sortedBy { it.large }.forEach { candidate ->
                ensureActive()
                val large = preview(candidate.large)
                val small = preview(candidate.small)
                // One that cannot be opened now is not looked at again before the next start.
                val isPiece = large != null && small != null && Prints.contains(large, small, Prints.PARTS[candidate.part])
                checked[candidate.large to candidate.small] = isPiece
                if (large != null && small != null) found[candidate.large to candidate.small] = isPiece
            }
            if (found.isNotEmpty()) files.addPairs(found)
            open.size > most
        }
    }

    private fun items(rows: List<StoredRow>) = rows.filter { it.hash != null }.map { Similarity.Item(it) }

    /** Another one for every change that matters for the groups. */
    private fun stamp(rows: List<StoredRow>, pieces: Int): String {
        var hash = 17L
        rows.forEach { hash = ((hash * 31 + it.id) * 31 + it.fileSize) * 31 + (it.hash ?: 0) + (it.color ?: 0) }
        return "${Prints.VERSION} ${rows.size} $pieces ${java.lang.Long.toHexString(hash)}"
    }

    private companion object {
        const val PREVIEWS = 48
        const val MOST_CHECKS = 600
        const val ONE_LOOK = 40
    }
}
