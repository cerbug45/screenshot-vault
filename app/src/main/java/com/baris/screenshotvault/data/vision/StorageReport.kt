package com.baris.screenshotvault.data.vision

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import com.baris.screenshotvault.core.database.InsightDao
import com.baris.screenshotvault.core.database.OrganizerDao
import com.baris.screenshotvault.core.database.STORAGE_COPY
import com.baris.screenshotvault.core.database.StoredRow
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.vision.Likeness
import com.baris.screenshotvault.core.vision.Prints
import com.baris.screenshotvault.core.vision.SimilarGroup
import com.baris.screenshotvault.data.removal.Origin
import com.baris.screenshotvault.di.ApplicationScope
import com.baris.screenshotvault.domain.model.Subcategory
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform

data class CategorySize(val categoryId: Long?, val images: Int, val bytes: Long)

/** The room on the device as a whole. */
data class DeviceRoom(val free: Long, val total: Long)

/** What takes up room and what could go. Nothing here removes anything. */
data class StorageReport(
    val rows: List<StoredRow> = emptyList(),
    val copies: List<SimilarGroup> = emptyList(),
    val similar: List<SimilarGroup> = emptyList(),
    /** The copies that show the same and say the same as the better image of their group. */
    val sure: List<StoredRow> = emptyList(),
    /** Tickets, bookings and appointments whose day has passed, and parcels and offers from some time ago. */
    val past: List<StoredRow> = emptyList(),
    /** Those that are safe in one of the user's own clouds. */
    val inCloud: List<StoredRow> = emptyList(),
    val large: List<StoredRow> = emptyList(),
    val old: List<StoredRow> = emptyList(),
    val low: List<StoredRow> = emptyList(),
    val categories: List<CategorySize> = emptyList(),
    /** Images not compared yet. */
    val waiting: Int = 0,
    /** Copies are still being looked for: the groups are not complete. */
    val isComparing: Boolean = false,
    /** The images whose file really can be deleted, each file only once. */
    private val deletable: Set<Long> = emptySet(),
    val room: DeviceRoom? = null,
) {
    val images: Int get() = rows.size
    val bytes: Long = rows.sumOf { it.fileSize }

    /** Taken up by copies this app has made. */
    val ownBytes: Long = rows.filter { it.storageType == STORAGE_COPY }.sumOf { it.fileSize }

    /** What deleting [chosen] with their files gives back. An image named twice counts once, and one that is not on the device not at all. */
    fun frees(chosen: Collection<StoredRow>): Long = chosen.distinctBy { it.id }.filter { it.id in deletable }.sumOf { it.fileSize }

    /** Everything that is suggested, apart from the best image of each group. */
    val suggested: List<StoredRow>
        get() = ((copies + similar).flatMap { it.images.drop(1) } + past + inCloud + old + low + large).distinctBy { it.id }

    companion object {
        private const val LARGE = 3L * 1024 * 1024
        private const val SMALL = 250_000L

        /** Photos blurred by a few pixels in a thousand fall below this, sharp ones with little in them stay above. */
        private const val BLURRED = 70f
        private const val DAYS_AFTER = 7L
        private const val DAYS_OF_A_PARCEL = 60L
        private val dated = setOf(DocumentType.FLIGHT, DocumentType.HOTEL, DocumentType.TRANSPORT, DocumentType.EVENT, DocumentType.APPOINTMENT).map { it.name }
        private val shortLived = setOf(Subcategory.SHOPPING_SHIPPING.id, Subcategory.SHOPPING_COUPON_DEAL.id)

        /** [writable] are the folders the app may delete in, [canAsk] says whether Android lets it ask about other files. */
        fun of(
            rows: List<StoredRow>, groups: List<SimilarGroup>, dismissed: Set<String>, sure: Set<Long>, waiting: Int, isComparing: Boolean,
            writable: List<String>, canAsk: Boolean, user: Int, room: DeviceRoom?, now: Long,
        ): StorageReport {
            val here = rows.associateBy { it.id }
            val open = groups.filter { it.key !in dismissed }.mapNotNull { group ->
                // An image may have been removed since the comparison.
                group.takeIf { it.images.all { image -> image.id in here } }
            }
            val (alike, copies) = open.partition { it.likeness.first() == Likeness.SIMILAR }
            val yearAgo = now - TimeUnit.DAYS.toMillis(365)
            val today = LocalDate.ofEpochDay(TimeUnit.MILLISECONDS.toDays(now)).toEpochDay()
            fun StoredRow.isPast() = !isFavorite && (
                (docType in dated && docDay != null && docDay < today - DAYS_AFTER) ||
                    (subcategoryId in shortLived && date in 1 until now - TimeUnit.DAYS.toMillis(DAYS_OF_A_PARCEL) && (docDay ?: 0) < today)
                )
            fun StoredRow.isLow() = width.toLong() * height < SMALL || (isPhoto && sharpness != null && sharpness < BLURRED)
            return StorageReport(
                rows, copies, alike,
                sure = copies.flatMap { it.images.drop(1) }.filter { it.id in sure && !it.isFavorite },
                past = rows.filter { it.isPast() }.sortedBy { it.date },
                inCloud = rows.filter { it.isInCloud }.sortedByDescending { it.fileSize },
                large = rows.filter { it.fileSize >= LARGE }.sortedByDescending { it.fileSize },
                old = rows.filter { it.date in 1 until yearAgo && !it.isFavorite }.sortedBy { it.date },
                low = rows.filter { it.isLow() }.sortedBy { it.width.toLong() * it.height },
                categories = rows.groupBy { it.categoryId }.map { (id, of) -> CategorySize(id, of.size, of.sumOf { it.fileSize }) }.sortedByDescending { it.bytes },
                waiting = waiting, isComparing = isComparing, deletable = deletable(rows, writable, canAsk, user), room = room,
            )
        }

        private fun deletable(rows: List<StoredRow>, writable: List<String>, canAsk: Boolean, user: Int): Set<Long> {
            val seen = HashSet<Any>()
            return rows.filter { row ->
                if (row.storageType == STORAGE_COPY) return@filter true
                val origin = Origin.of(row.uri, user)
                val can = writable.any { row.uri.startsWith(it) } || (canAsk && origin != Origin.Elsewhere)
                // The same file can be in the app twice. Deleting it frees its room once.
                can && (origin !is Origin.Media || seen.add(origin.id))
            }.mapTo(HashSet()) { it.id }
        }

        /** Two copies say the same if hardly a word of one is missing in the other. */
        fun saysTheSame(a: String, b: String): Boolean {
            val first = words(a)
            val second = words(b)
            if (first.isEmpty() && second.isEmpty()) return true
            val shared = first.count { it in second }
            return shared >= SAME_WORDS * maxOf(first.size, second.size)
        }

        private const val SAME_WORDS = 0.9
        private fun words(text: String) = Regex("""[\p{L}\p{N}]{2,}""").findAll(text.lowercase()).map { it.value }.toSet()
    }
}

@Singleton
class StorageAnalyzer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val insights: InsightDao,
    organizer: OrganizerDao,
    private val finder: SimilarFinder,
    @ApplicationScope scope: CoroutineScope,
) {
    private class Found(val groups: List<SimilarGroup>, val sure: Set<Long>, val isComplete: Boolean)

    /** While texts are being read the table changes several times a second. Going through all of it each time would only slow that down. */
    private val rows = insights.observeStored().conflate().transform {
        emit(it)
        delay(REFRESH_MS)
    }.shareIn(scope, SharingStarted.WhileSubscribed(KEEP_MS), replay = 1)

    @Volatile
    private var latest: List<StoredRow>? = null

    /** Marking a favorite changes nothing about copies, and comparing thousands of images is not done for it. */
    private val found: Flow<Found?> = rows
        .distinctUntilChanged { a, b -> a.size == b.size && a.indices.all { a[it].id == b[it].id && a[it].hash == b[it].hash && a[it].fileSize == b[it].fileSize } }
        .onEach { latest = it }
        .conflate()
        .transform<List<StoredRow>, Found?> { rows ->
            var groups = finder.known(rows)
            var sure = sure(groups)
            emit(Found(groups, sure, false))
            // Then the slow part, a little at a time, as long as nothing new has come.
            while (finder.look(rows) && latest === rows) {
                val now = finder.known(rows)
                if (now == groups) continue
                groups = now
                sure = sure(groups)
                emit(Found(groups, sure, false))
            }
            if (latest === rows) finder.known(rows).let { emit(Found(it, if (it == groups) sure else sure(it), true)) }
        }
        .onStart { emit(null) }

    private suspend fun sure(groups: List<SimilarGroup>): Set<Long> {
        val copies = groups.filter { Likeness.COPY in it.likeness }
        val texts = copies.flatMap { group -> group.images.map { it.id } }.chunked(500).flatMap { insights.texts(it) }.associate { it.id to it.extractedText }
        return copies.flatMapTo(HashSet()) { group ->
            val best = texts[group.images.first().id].orEmpty()
            group.images.drop(1).filterIndexed { index, row -> group.likeness[index] == Likeness.COPY && StorageReport.saysTheSame(best, texts[row.id].orEmpty()) }.map { it.id }
        }
    }

    /** Kept for a while, so that going from one screen to the next does not start over. Null while working. */
    val report: StateFlow<StorageReport?> = combine(rows, found, organizer.observeDismissals(), insights.observeUnprintedCount(Prints.VERSION)) { rows, found, dismissed, waiting ->
        StorageReport.of(
            rows, found?.groups.orEmpty(), dismissed.toSet(), found?.sure.orEmpty(), waiting, found?.isComplete != true,
            context.contentResolver.persistedUriPermissions.filter { it.isWritePermission }.map { "${it.uri}/document/" },
            canAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R, user = Process.myUid() / 100_000, room = room(), now = System.currentTimeMillis(),
        )
    }
        .catch { emit(StorageReport()) }
        .stateIn(scope, SharingStarted.WhileSubscribed(KEEP_MS), null)

    private fun room(): DeviceRoom? = runCatching {
        val stats = context.getSystemService(StorageStatsManager::class.java)
        DeviceRoom(stats.getFreeBytes(StorageManager.UUID_DEFAULT), stats.getTotalBytes(StorageManager.UUID_DEFAULT))
    }.getOrNull()

    private companion object {
        const val REFRESH_MS = 1_500L
        const val KEEP_MS = 60_000L
    }
}
