package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.StoredRow
import com.baris.screenshotvault.core.vision.Likeness
import com.baris.screenshotvault.core.vision.SimilarGroup
import com.baris.screenshotvault.data.removal.Origin
import com.baris.screenshotvault.data.vision.ComparisonFiles
import com.baris.screenshotvault.data.vision.StorageReport
import com.baris.screenshotvault.domain.model.Subcategory
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val now = TimeUnit.DAYS.toMillis(20_000)
    private fun row(
        id: Long, uri: String = "content://media/external/images/media/$id", size: Long = 1_000, type: String = "REFERENCE", favorite: Boolean = false,
        date: Long = now - 1, category: Long? = null, sub: Long? = null, doc: String? = null, day: Long? = null, cloud: Boolean = false, width: Int = 1_080, height: Int = 2_400,
    ) = StoredRow(id, uri, id, null, null, null, width, height, size, date, type, favorite, false, category, sub, doc, day, cloud)

    private fun report(
        rows: List<StoredRow>, groups: List<SimilarGroup> = emptyList(), sure: Set<Long> = emptySet(), dismissed: Set<String> = emptySet(),
        writable: List<String> = emptyList(), canAsk: Boolean = true,
    ) = StorageReport.of(rows, groups, dismissed, sure, 0, false, writable, canAsk, 0, null, now)

    @Test
    fun addressesOfImages() {
        assertEquals(Origin.Media(12), Origin.of("content://media/external/images/media/12"))
        assertEquals(Origin.Media(12), Origin.of("content://media/external_primary/file/12"))
        assertEquals(Origin.Media(12), Origin.of("content://media/picker/0/com.android.providers.media.photopicker/media/12"))
        assertEquals(Origin.Media(12), Origin.of("content://media/picker_get_content/0/com.android.providers.media.photopicker/media/12?x=1"))
        assertEquals(Origin.Media(12), Origin.of("content://com.android.providers.media.documents/document/image%3A12"))
        assertEquals(Origin.Media(12), Origin.of("content://com.android.providers.downloads.documents/document/msf%3A12"))
        assertEquals(Origin.File, Origin.of("content://com.android.providers.downloads.documents/document/raw%3A%2Fsdcard%2Fa.png"))
        assertEquals(Origin.File, Origin.of("content://com.android.externalstorage.documents/tree/primary%3APictures/document/primary%3APictures%2Fa.png"))
    }

    @Test
    fun whatIsNotOnThisDeviceCannotBeDeleted() {
        // Google Photos hands out images that are only in the cloud under another name.
        assertEquals(Origin.Elsewhere, Origin.of("content://media/picker/0/com.google.android.apps.photos.cloudpicker/media/ab12"))
        assertEquals(Origin.Elsewhere, Origin.of("content://media/picker/10/com.android.providers.media.photopicker/media/12"))
        assertEquals(Origin.Media(12), Origin.of("content://media/picker/10/com.android.providers.media.photopicker/media/12", user = 10))
        assertEquals(Origin.Elsewhere, Origin.of("content://com.google.android.apps.docs.storage/document/acc%3D1"))
        assertEquals(Origin.Elsewhere, Origin.of("file:///data/user/0/com.baris.screenshotvault/files/a.png"))
        assertEquals(Origin.Elsewhere, Origin.of(""))
    }

    @Test
    fun onlyWhatCanBeDeletedCounts() {
        val copy = row(1, "file:///a", size = 10, type = "COPY")
        val picked = row(2, size = 100)
        val again = row(3, "content://media/picker/0/com.android.providers.media.photopicker/media/2", size = 100)
        val drive = row(4, "content://com.google.android.apps.docs.storage/document/1", size = 1_000)
        val inFolder = row(5, "content://com.android.externalstorage.documents/tree/p/document/p%2Fa.png", size = 10_000)
        val rows = listOf(copy, picked, again, drive, inFolder)
        val asking = report(rows)
        assertEquals(11_210L, asking.bytes)
        assertEquals(10L, asking.ownBytes)
        // The file that is there twice counts once, the one in Drive not at all.
        assertEquals(10_110L, asking.frees(rows + rows))
        // Before Android 11 there is no asking: what remains is the app's own copy and folders it may write to.
        assertEquals(10L, report(rows, canAsk = false).frees(rows))
        val writable = listOf("content://com.android.externalstorage.documents/tree/p/document/")
        assertEquals(10_010L, report(rows, canAsk = false, writable = writable).frees(rows))
    }

    @Test
    fun theBestOfEachGroupStays() {
        val rows = (1L..6L).map { row(it, favorite = it == 5L) }
        val copies = SimilarGroup(listOf(rows[0], rows[1], rows[2]), listOf(Likeness.COPY, Likeness.CROP))
        val favorites = SimilarGroup(listOf(rows[3], rows[4]), listOf(Likeness.COPY))
        val found = report(rows, listOf(copies, favorites), sure = setOf(2, 5))
        assertEquals(listOf(2L), found.sure.map { it.id })
        assertFalse(found.suggested.any { it.id == 1L || it.id == 4L })
        assertTrue(report(rows, listOf(copies), dismissed = setOf(copies.key)).copies.isEmpty())
        // One of its images has been removed in the meantime.
        assertTrue(report(rows.drop(1), listOf(copies)).copies.isEmpty())
    }

    @Test
    fun ticketsAreSuggestedOnceTheirDayHasPassed() {
        val today = 20_000L
        val rows = listOf(
            row(1, doc = "FLIGHT", day = today - 8), row(2, doc = "FLIGHT", day = today - 6), row(3, doc = "FLIGHT", day = today + 30), row(4, doc = "FLIGHT"),
            row(5, doc = "INVOICE", day = today - 100), row(6, doc = "HOTEL", day = today - 100, favorite = true),
            row(7, sub = Subcategory.SHOPPING_SHIPPING.id, date = now - TimeUnit.DAYS.toMillis(61)),
            row(8, sub = Subcategory.SHOPPING_SHIPPING.id, date = now - TimeUnit.DAYS.toMillis(59)),
            // An offer that is still good.
            row(9, sub = Subcategory.SHOPPING_COUPON_DEAL.id, date = now - TimeUnit.DAYS.toMillis(61), day = today + 5),
        )
        assertEquals(setOf(1L, 7L), report(rows).past.map { it.id }.toSet())
    }

    @Test
    fun categoriesAreSortedBySize() {
        val rows = listOf(row(1, size = 5, category = 1), row(2, size = 6, category = 1), row(3, size = 100, category = 2), row(4, size = 1, cloud = true))
        val found = report(rows)
        assertEquals(listOf(2L, 1L, null), found.categories.map { it.categoryId })
        assertEquals(listOf(100L, 11L, 1L), found.categories.map { it.bytes })
        assertEquals(listOf(4L), found.inCloud.map { it.id })
    }

    @Test
    fun copiesThatSaySomethingElseAreNotSure() {
        val receipt = "Migros toplam 120,50 TL süt ekmek peynir yumurta domates salatalık zeytin"
        assertTrue(StorageReport.saysTheSame(receipt, "MIGROS\nToplam 120,50 TL\nsüt ekmek peynir yumurta domates salatalık zeytin"))
        assertFalse(StorageReport.saysTheSame(receipt, "Migros toplam 98,10 TL süt ekmek peynir yumurta"))
        assertFalse(StorageReport.saysTheSame(receipt, ""))
        assertTrue(StorageReport.saysTheSame("", ""))
    }

    @Test
    fun whatWasComparedIsRemembered() {
        val files = ComparisonFiles(folder.root.resolve("comparison"))
        assertTrue(files.readPairs().isEmpty())
        files.addPairs(mapOf((1L to 2L) to true))
        files.addPairs(mapOf((1L to 3L) to false))
        assertEquals(mapOf((1L to 2L) to true, (1L to 3L) to false), files.readPairs())
        val rows = (1L..3L).map { row(it) }
        val here = rows.associateBy { it.id }
        val groups = listOf(SimilarGroup(listOf(rows[2], rows[0]), listOf(Likeness.SIMILAR)))
        files.writeGroups("s1", groups)
        assertEquals(groups, files.readGroups("s1", here))
        assertNull(files.readGroups("s2", here))
        assertNull(files.readGroups("s1", here - 3L))
        files.writeGroups("s3", emptyList())
        assertEquals(emptyList<SimilarGroup>(), files.readGroups("s3", here))
        folder.root.resolve("comparison/groups.txt").writeText("s4\nbroken")
        assertNull(files.readGroups("s4", here))
    }
}
