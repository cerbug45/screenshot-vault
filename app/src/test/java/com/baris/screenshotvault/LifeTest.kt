package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.TripEntity
import com.baris.screenshotvault.core.database.TripItemEntity
import com.baris.screenshotvault.core.insight.Airports
import com.baris.screenshotvault.core.insight.DocumentReader
import com.baris.screenshotvault.core.insight.Finance
import com.baris.screenshotvault.core.insight.Money
import com.baris.screenshotvault.core.insight.Period
import com.baris.screenshotvault.core.insight.ProductName
import com.baris.screenshotvault.core.insight.Products
import com.baris.screenshotvault.core.insight.Spending
import com.baris.screenshotvault.core.insight.Trips
import com.baris.screenshotvault.domain.model.TagSource
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LifeTest {
    private fun doc(
        id: Long, type: String, day: LocalDate? = null, total: Long? = null, currency: String? = "TRY", spending: String? = null, merchant: String? = null,
        place: String? = null, endDay: LocalDate? = null, minute: Int? = null,
    ) = DocumentEntity(id, 1, type, 1f, merchant, day?.toEpochDay(), minute, endDay?.toEpochDay(), total, currency, null, null, place, null, spending)

    private val march = LocalDate.of(2026, 3, 10)

    @Test
    fun spendingIsAddedUpPerCurrencyAndOnce() {
        val documents = listOf(
            doc(1, "RECEIPT", march, 1000, spending = "GROCERIES", merchant = "A"), doc(2, "RECEIPT", march, 1000, spending = "GROCERIES", merchant = "a"),
            doc(3, "INVOICE", march.plusDays(5), 5000, spending = "BILLS"), doc(4, "RECEIPT", march, 700, currency = "EUR", spending = "DINING"),
            doc(5, "RECEIPT", march), doc(6, "RECEIPT", march.plusMonths(2), 300), doc(7, "RECEIPT", null, 900),
        )
        val month = Finance.report(documents, Period.month(YearMonth.of(2026, 3)))
        assertEquals(listOf("TRY" to 6000L, "EUR" to 700L), month.currencies.map { it.currency to it.total })
        assertEquals(listOf(Spending.BILLS to 5000L, Spending.GROCERIES to 1000L), month.currencies[0].byCategory)
        assertEquals(listOf(3L, 4L, 1L), month.documents.map { it.screenshotId })
        assertEquals(listOf(5L), month.withoutAmount.map { it.screenshotId })
        assertTrue(month.currencies[0].byMonth.isEmpty())

        val year = Finance.report(documents, Period.year(2026))
        assertEquals(6300L, year.currencies[0].total)
        assertEquals(300L, year.currencies[0].byMonth[4])
        assertEquals(listOf(7L), Finance.undated(documents).map { it.screenshotId })
    }

    @Test
    fun brandAndModelAreReadFromAName() {
        assertEquals(ProductName("Sony WH-1000XM5 Kulaklık", "Sony", "WH-1000XM5"), Products.read("Sony WH-1000XM5 Kulaklık"))
        assertEquals(ProductName("Samsung Galaxy SM-A546 128GB", "Samsung", "SM-A546"), Products.read("Samsung Galaxy SM-A546 128GB"))
        assertEquals(ProductName("Süt 1L", null, null), Products.read("Süt 1L"))
        assertEquals("New Balance", Products.read("new balance 574 ayakkabı").brand)
    }

    @Test
    fun aPriceBelongsToTheNameItStandsWith() {
        val text = "Kampanya\nSony WH-1000XM5\n9.499,00 TL\nJBL Tune 510 1.299,00 TL"
        assertEquals(Money(949_900, "TRY"), Products.priceIn(text, "Sony WH-1000XM5 Kulaklık", "WH-1000XM5"))
        assertEquals(Money(129_900, "TRY"), Products.priceIn(text, "JBL Tune 510", null))
        assertNull(Products.priceIn(text, "Kampanya", null))
        assertNull(Products.priceIn(text, "Bose QC45", "QC45"))
    }

    @Test
    fun aWarrantyEndsTheDayBefore() {
        assertEquals(LocalDate.of(2028, 3, 9), Products.warrantyEnd(march, 24))
        assertNull(Products.warrantyEnd(null, 24))
        assertEquals(-1L, Products.daysLeft(march, march.plusDays(1)))
    }

    private val flight = doc(1, "FLIGHT", march, place = "IST → AYT", minute = 500)
    private val stay = doc(2, "HOTEL", march, endDay = march.plusDays(6), merchant = "Deniz Otel")
    private val back = doc(3, "FLIGHT", march.plusDays(7), place = "AYT → IST")
    private val concert = doc(4, "EVENT", march.plusMonths(3))

    @Test
    fun ticketsAndBookingsBecomeATrip() {
        val plan = Trips.plan(listOf(back, flight, stay, concert), emptyList(), emptyList(), "Seyahat")
        val (trip, items) = plan.changed.single()
        assertEquals("Antalya", trip.name)
        assertEquals(march.toEpochDay() to march.plusDays(7).toEpochDay(), trip.startDay to trip.endDay)
        assertEquals(setOf(1L, 2L, 3L), items.toSet())
    }

    @Test
    fun whatTheUserDecidedAboutATripStays() {
        val trip = TripEntity(9, "Yaz tatili", march.toEpochDay(), march.plusDays(1).toEpochDay(), isEdited = true)
        val stored = listOf(TripItemEntity(9, 1, TagSource.AUTO), TripItemEntity(9, 2, TagSource.USER, isRemoved = true))
        val plan = Trips.plan(listOf(flight, stay), listOf(trip, TripEntity(10, "Eski", 1, 2)), stored, "Seyahat")
        assertEquals(trip to listOf(1L), plan.changed.single())
        assertEquals(listOf(10L), plan.obsolete)
        assertTrue(Trips.plan(emptyList(), listOf(trip), stored, "Seyahat").obsolete.isEmpty())
    }

    @Test
    fun whereATripLeads() {
        assertEquals("Antalya", Airports.destination("İstanbul → Antalya"))
        assertEquals("London", Airports.destination("SAW → LHR"))
        assertEquals("XYZ", Airports.destination("SAW → XYZ"))
        val today = LocalDate.of(2026, 3, 1)
        assertEquals("İstanbul → Antalya", DocumentReader.read("BİNİŞ KARTI\nKapı - Koltuk\nİstanbul - Antalya\n24 Ocak 2027", null, null, today).place)
        assertEquals("IST → AYT", DocumentReader.read("Boarding pass\nFlight TK2408\nIST - AYT\nGate 12", null, null, today).place)
    }
}
