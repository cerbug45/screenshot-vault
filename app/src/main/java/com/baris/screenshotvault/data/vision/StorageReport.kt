package com.baris.screenshotvault.data.vision

import com.baris.screenshotvault.core.database.InsightDao
import com.baris.screenshotvault.core.database.OrganizerDao
import com.baris.screenshotvault.core.database.STORAGE_COPY
import com.baris.screenshotvault.core.database.StoredRow
import com.baris.screenshotvault.core.vision.Likeness
import com.baris.screenshotvault.core.vision.Prints
import com.baris.screenshotvault.core.vision.SimilarGroup
import com.baris.screenshotvault.di.ApplicationScope
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.delay

/** What takes up room and what could go. Nothing here removes anything. */
data class StorageReport(
    val images: Int,
    val bytes: Long,
    /** Taken up by copies this app has made; only these are freed when an image is removed from the app. */
    val ownBytes: Long,
    val copies: List<SimilarGroup>,
    val similar: List<SimilarGroup>,
    val large: List<StoredRow>,
    val old: List<StoredRow>,
    val low: List<StoredRow>,
    /** Images not compared yet. */
    val waiting: Int,
) {
    val savings: Long get() = copies.sumOf { it.savings }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class StorageAnalyzer @Inject constructor(
    insights: InsightDao,
    organizer: OrganizerDao,
    private val finder: SimilarFinder,
    @ApplicationScope scope: CoroutineScope,
) {
    /** Marking a favorite changes nothing about copies, and comparing thousands of images is not done for it. */
    private val groups = insights.observeStored()
        .distinctUntilChanged { a, b -> a.size == b.size && a.indices.all { a[it].id == b[it].id && a[it].crops == b[it].crops && a[it].fileSize == b[it].fileSize } }
        .conflate()
        .transform {
            emit(finder.find(it))
            // While prints are still being taken there is always something new.
            delay(REFRESH_MS)
        }

    /** Kept for a while, so that going from one screen to the next does not start over. Null while working. */
    val report: StateFlow<StorageReport?> = combine(
        insights.observeStored(), groups, organizer.observeDismissals(), insights.observeUnprintedCount(Prints.VERSION),
    ) { rows, groups, dismissed, waiting ->
        val here = rows.associateBy { it.id }
        val open = groups.filter { it.key !in dismissed }.mapNotNull { group ->
            // An image may have been removed since the comparison.
            group.takeIf { it.images.all { image -> image.id in here } }
        }
        val yearAgo = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(365)
        StorageReport(
            rows.size, rows.sumOf { it.fileSize }, rows.filter { it.storageType == STORAGE_COPY }.sumOf { it.fileSize },
            open.filter { it.likeness.first() != Likeness.SIMILAR }, open.filter { it.likeness.first() == Likeness.SIMILAR },
            large = rows.filter { it.fileSize >= LARGE }.sortedByDescending { it.fileSize },
            old = rows.filter { it.date in 1 until yearAgo && !it.isFavorite }.sortedBy { it.date },
            low = rows.filter { it.isLow() }.sortedBy { it.width.toLong() * it.height },
            waiting = waiting,
        )
    }
        .catch { emit(StorageReport(0, 0, 0, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), 0)) }
        .stateIn(scope, SharingStarted.WhileSubscribed(60_000), null)

    private fun StoredRow.isLow() = width.toLong() * height < SMALL || (isPhoto && sharpness != null && sharpness < BLURRED)

    companion object {
        private const val REFRESH_MS = 3_000L
        private const val LARGE = 3L * 1024 * 1024
        private const val SMALL = 250_000L

        /** Photos blurred by a few pixels in a thousand fall below this, sharp ones with little in them stay above. */
        private const val BLURRED = 70f
    }
}
