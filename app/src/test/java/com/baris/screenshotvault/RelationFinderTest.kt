package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.RelationInput
import com.baris.screenshotvault.core.insight.DayGroups
import com.baris.screenshotvault.core.insight.RelationFinder
import com.baris.screenshotvault.core.insight.RelationKind
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelationFinderTest {
    private fun image(
        id: Long, text: String = "", type: String? = null, merchant: String? = null, day: Long? = null, endDay: Long? = null,
        total: Long? = null, reference: String? = null, photoOn: LocalDate? = null,
    ) = RelationInput(
        id, text, photoOn?.atTime(12, 0)?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0, photoOn != null,
        type, merchant, day, endDay, total, "TRY", reference,
    )

    private fun find(vararg images: RelationInput) = RelationFinder.find(images.map { RelationFinder.Profile(it) })
        .associate { (it.first to it.second) to it.kind }

    @Test
    fun anInvoiceBelongsToItsPayment() {
        val found = find(
            image(1, type = "INVOICE", day = 100, total = 5000), image(2, type = "PAYMENT", day = 104, total = 5000),
            image(3, type = "PAYMENT", day = 300, total = 5000), image(4, type = "PAYMENT", day = 104, total = 4999),
        )
        assertEquals(mapOf((1L to 2L) to RelationKind.DOCUMENT), found)
    }

    @Test
    fun theSameNumberContactOrRareWordsJoinImages() {
        assertEquals(
            RelationKind.DOCUMENT,
            find(image(1, type = "ORDER", reference = "AB-90417"), image(2, type = "INVOICE", reference = "ab90417"))[1L to 2L],
        )
        assertEquals(RelationKind.PERSON, find(image(1, "Ara: 0532 123 45 67"), image(2, "+90 532 123 45 67 Ada"))[1L to 2L])
        assertEquals(
            RelationKind.PRODUCT,
            find(image(1, "Kablosuz kulaklık X200", "ORDER"), image(2, "Garanti kablosuz kulaklık", "WARRANTY"))[1L to 2L],
        )
        val topic = "mitokondri ribozom sitoplazma lizozom"
        assertEquals(RelationKind.TOPIC, find(image(1, "$topic hücre"), image(2, "Sınav: $topic"))[1L to 2L])
        assertTrue(find(image(1, "Merhaba nasılsın"), image(2, "Merhaba bugün hava güzel")).isEmpty())
    }

    @Test
    fun aWordInManyImagesJoinsNone() {
        val many = (1L..9L).map { image(it, "Ayarlar Bildirimler Gizlilik Hesap Görünüm") }.toTypedArray()
        assertTrue(find(*many).isEmpty())
    }

    @Test
    fun tripsAndEventsAreFoundByTheirDays() {
        val day = LocalDate.of(2026, 7, 10)
        val found = find(
            image(1, type = "FLIGHT", day = day.toEpochDay()), image(2, type = "HOTEL", day = day.toEpochDay(), endDay = day.toEpochDay() + 7),
            image(3, type = "FLIGHT", day = day.toEpochDay() + 9), image(4, type = "FLIGHT", day = day.toEpochDay() + 60),
            image(5, type = "EVENT", day = day.toEpochDay() + 100), image(6, photoOn = day.plusDays(100)), image(7, photoOn = day.plusDays(101)),
        )
        assertEquals(setOf(1L to 2L, 1L to 3L, 2L to 3L), found.filterValues { it == RelationKind.TRIP }.keys)
        assertEquals(setOf(5L to 6L), found.filterValues { it == RelationKind.EVENT }.keys)
    }

    @Test
    fun daysAreGroupedAcrossLongStays() {
        assertEquals(listOf(listOf(0, 1, 2), listOf(3)), DayGroups.of(listOf(10L to 10L, 10L to 17L, 19L to 19L, 40L to 40L)))
    }

    @Test
    fun aLargeLibraryIsLimited() {
        val images = (1L..3000L).map { image(it, "kelime$it ortak${it / 3} ortaks${it / 3} ortakt${it / 3} ortaku${it / 3} genel yazı metni", null) }
        val found = RelationFinder.find(images.map { RelationFinder.Profile(it) })
        assertTrue(found.isNotEmpty())
        assertTrue(found.flatMap { listOf(it.first, it.second) }.groupingBy { it }.eachCount().values.all { it <= 20 })
    }
}
