package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.ProductEntity
import com.baris.screenshotvault.core.database.ReminderEntity
import com.baris.screenshotvault.core.insight.ReminderIdeas
import com.baris.screenshotvault.core.insight.ReminderReason
import com.baris.screenshotvault.core.insight.RepeatRule
import com.baris.screenshotvault.feature.reminder.calendarEvent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    private val now = LocalDateTime.of(2026, 12, 27, 10, 0)

    private fun millis(time: LocalDateTime, zone: ZoneId = this.zone) = time.atZone(zone).toInstant().toEpochMilli()

    private fun next(rule: RepeatRule, due: LocalDateTime, now: LocalDateTime, zone: ZoneId = this.zone) =
        rule.next(millis(due, zone), millis(now, zone), zone)?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }

    @Test
    fun repetitionsKeepTheirDayAndHour() {
        val due = LocalDateTime.of(2026, 1, 31, 9, 0)
        assertNull(next(RepeatRule.NONE, due, now))
        assertEquals(LocalDateTime.of(2026, 12, 28, 9, 0), next(RepeatRule.DAILY, due, now))
        assertEquals(LocalDateTime.of(2027, 1, 2, 9, 0), next(RepeatRule.WEEKLY, due, now))
        // The shorter February does not change the months after it.
        assertEquals(LocalDateTime.of(2026, 2, 28, 9, 0), next(RepeatRule.MONTHLY, due, due))
        assertEquals(LocalDateTime.of(2026, 3, 31, 9, 0), next(RepeatRule.MONTHLY, due, LocalDateTime.of(2026, 3, 1, 0, 0)))
        assertEquals(LocalDateTime.of(2027, 1, 31, 9, 0), next(RepeatRule.YEARLY, due, now))
    }

    @Test
    fun theHourStaysAcrossDaylightSaving() {
        val berlin = ZoneId.of("Europe/Berlin")
        val due = LocalDateTime.of(2026, 3, 28, 9, 0)
        assertEquals(LocalDateTime.of(2026, 3, 29, 9, 0), next(RepeatRule.DAILY, due, due, berlin))
    }

    private fun doc(id: Long, type: String, day: LocalDate? = null, endDay: LocalDate? = null, minute: Int? = null) =
        DocumentEntity(id, 1, type, 1f, "Firma", day?.toEpochDay(), minute, endDay?.toEpochDay())

    private fun ideas(vararg documents: DocumentEntity, open: List<ReminderEntity> = emptyList(), taken: Set<String> = emptySet(), products: List<ProductEntity> = emptyList()) =
        ReminderIdeas.of(documents.toList(), products, open, taken, now)

    @Test
    fun onlyDaysAheadAreSuggested() {
        val found = ideas(
            doc(1, "WARRANTY", endDay = LocalDate.of(2027, 6, 1)), doc(2, "WARRANTY", endDay = LocalDate.of(2026, 6, 1)),
            doc(3, "FLIGHT", LocalDate.of(2027, 1, 24)), doc(4, "RECEIPT", LocalDate.of(2027, 1, 24)), doc(5, "INVOICE", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 28)),
        )
        assertEquals(listOf(5L to ReminderReason.DUE, 3L to ReminderReason.DEPARTURE, 1L to ReminderReason.WARRANTY), found.map { it.imageId to it.reason })
        assertEquals(LocalDateTime.of(2027, 5, 18, 9, 0), found.last().at)
        assertEquals(LocalDateTime.of(2027, 1, 23, 18, 0), found[1].at)
        // The usual time has passed, so it is as soon as it still helps.
        assertEquals(LocalDateTime.of(2026, 12, 27, 11, 0), found[0].at)
    }

    @Test
    fun whatIsSettledIsNotSuggestedAgain() {
        val flight = doc(3, "FLIGHT", LocalDate.of(2027, 1, 24))
        val key = ideas(flight).single().key
        assertTrue(ideas(flight, taken = setOf(key)).isEmpty())
        assertEquals(1, ideas(flight.copy(day = flight.day!! + 1), taken = setOf(key)).size)
        assertTrue(ideas(flight, open = listOf(ReminderEntity(1, "x", 1, "NONE", screenshotId = 3, createdAt = 1))).isEmpty())
        val product = ProductEntity(7, "Kulaklık", day = LocalDate.of(2026, 1, 1).toEpochDay(), warrantyMonths = 24, createdAt = 1)
        assertEquals(LocalDate.of(2027, 12, 31), ideas(products = listOf(product)).single().day)
    }

    @Test
    fun calendarEventsHaveATimeOrWholeDays() {
        val flight = calendarEvent(doc(1, "FLIGHT", LocalDate.of(2027, 1, 24), minute = 575), "Uçuş")!!
        assertEquals(LocalDateTime.of(2027, 1, 24, 9, 35), flight.start)
        assertTrue(!flight.wholeDay)
        val stay = calendarEvent(doc(2, "HOTEL", LocalDate.of(2027, 1, 24), LocalDate.of(2027, 1, 26)), "Otel")!!
        assertEquals(LocalDate.of(2027, 1, 27).atStartOfDay(), stay.end)
        assertTrue(stay.wholeDay)
        assertNull(calendarEvent(doc(3, "HOTEL"), "Otel"))
    }
}
