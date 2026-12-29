package com.baris.screenshotvault

import com.baris.screenshotvault.core.insight.DayReader
import com.baris.screenshotvault.core.insight.DocumentReader
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.LineItem
import com.baris.screenshotvault.core.insight.Money
import com.baris.screenshotvault.core.insight.MoneyReader
import com.baris.screenshotvault.core.insight.Spending
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentReaderTest {
    private val today = LocalDate.of(2026, 12, 27)

    private fun read(text: String) = DocumentReader.read(text.trimIndent(), null, null, today)

    @Test
    fun amountsInEveryNotation() {
        mapOf(
            "382,15 TL" to Money(38215, "TRY"), "₺1.250" to Money(125000, "TRY"), "1.234,56 €" to Money(123456, "EUR"),
            "$1,234.56" to Money(123456, "USD"), "Rp 150.000" to Money(15000000, "IDR"), "R$ 10,5" to Money(1050, "BRL"),
            "Toplam 42,50" to Money(4250, null), "EUR 12.00" to Money(1200, "EUR"),
        ).forEach { (text, money) -> assertEquals(text, listOf(money), MoneyReader.find(text)) }
        listOf("Fiş No 4821", "12:45", "12.11.2026", "0555 123 45 67", "v1.2.3").forEach {
            assertEquals(it, emptyList<Money>(), MoneyReader.find(it))
        }
        assertEquals(125050L, MoneyReader.parse("1.250,5"))
        assertNull(MoneyReader.parse("12 elma"))
    }

    @Test
    fun datesInSevenLanguages() {
        val day = LocalDate.of(2026, 12, 3)
        listOf(
            "03.12.2026", "3/12/2026", "2026-12-03", "3 Aralık 2026", "3. Dezember 2026", "3 décembre 2026",
            "3 de diciembre de 2026", "3 de dezembro de 2026", "3 Desember 2026", "December 3, 2026", "03 ARA 26",
        ).forEach { assertEquals(it, day, DayReader.find("Tarih: $it").single().day) }
        assertEquals(LocalDate.of(2026, 3, 12), DayReader.find("03/12/2026", monthBeforeDay = true).single().day)
        listOf("31.02.2026", "1.250,00", "10.0.0.1", "99.99.9999").forEach { assertTrue(it, DayReader.find(it).isEmpty()) }
        assertEquals(8 * 60 + 35, DayReader.time("Biniş 08.35"))
        assertNull(DayReader.time("12.50 TL"))
    }

    @Test
    fun aTurkishReceipt() {
        val facts = read(
            """
            MARKET LALE A.Ş.
            Atatürk Cad. No:12 Kadıköy
            TARİH: 03.12.2026  SAAT: 18:42
            FİŞ NO: 0482
            SÜT 1 L            *42,50
            EKMEK              *15,00
            2 x PEYNİR 500 G   *189,90
            ARA TOPLAM         *247,40
            TOPKDV             *22,49
            TOPLAM             *247,40
            NAKİT              *250,00
            PARA ÜSTÜ          *2,60
            """,
        )
        assertEquals(DocumentType.RECEIPT, facts.type)
        assertEquals("MARKET LALE A.Ş", facts.merchant)
        assertEquals(LocalDate.of(2026, 12, 3), facts.day)
        assertEquals(18 * 60 + 42, facts.minute)
        assertEquals(24740L, facts.totalMinor)
        assertEquals(2249L, facts.taxMinor)
        assertEquals(listOf(LineItem("SÜT 1 L", 4250), LineItem("EKMEK", 1500), LineItem("PEYNİR 500 G", 18990)), facts.items)
        assertEquals(Spending.GROCERIES, facts.spending)
    }

    @Test
    fun invoicesFromOtherCountries() {
        val german = read("Müller GmbH\nRechnung\nRechnungsnummer: RE-20431\nDatum: 05.11.2026\nZwischensumme 100,00 €\nMwSt 19% 19,00 €\nGesamtbetrag 119,00 €\nFällig am 19.11.2026")
        assertEquals(DocumentType.INVOICE, german.type)
        assertEquals(listOf("Müller GmbH", 11900L, "EUR", 1900L, "RE-20431"), listOf(german.merchant, german.totalMinor, german.currency, german.taxMinor, german.reference))
        assertEquals(LocalDate.of(2026, 11, 5) to LocalDate.of(2026, 11, 19), german.day to german.endDay)
        val american = read("Acme Inc\nInvoice\nInvoice number: 10-9983\nDate 11/12/2026\nSubtotal $90.00\nTax $9.00\nTotal due $99.00")
        assertEquals(LocalDate.of(2026, 11, 12), american.day)
        assertEquals(9900L to "USD", american.totalMinor to american.currency)
    }

    @Test
    fun aFlightAHotelAndAConcert() {
        val flight = read("BOARDING PASS\nPNR: X7K2QP\nIST → ESB\nUçuş TK2124\n14 Ocak 2027\nBiniş 08:35  Kapı 214  Koltuk 12A")
        assertEquals(DocumentType.FLIGHT, flight.type)
        assertEquals(listOf(LocalDate.of(2027, 1, 14), 8 * 60 + 35, "X7K2QP", "IST → ESB"), listOf(flight.day, flight.minute, flight.reference, flight.place))
        val hotel = read("Rezervasyonunuz onaylandı\nDeniz Butik Otel\nGiriş tarihi: 14.01.2027\nÇıkış tarihi: 17.01.2027\n3 gece, 2 misafir\nToplam 9.600 TL")
        assertEquals(DocumentType.HOTEL, hotel.type)
        assertEquals("Deniz Butik Otel", hotel.merchant)
        assertEquals(LocalDate.of(2027, 1, 14) to LocalDate.of(2027, 1, 17), hotel.day to hotel.endDay)
        assertEquals(960000L, hotel.totalMinor)
        assertEquals(DocumentType.EVENT, read("KONSER BİLETİ\nSahne A  Sıra 5\n20.02.2027 21:00").type)
    }

    @Test
    fun ordinaryTextIsNoDocument() {
        listOf(
            "", "Yarın kaçta buluşuyoruz?\n10.30 uygun mu?\nOlur, kafede görüşürüz",
            "Fatura nasıl kesilir? Fatura düzenlemek için şu adımları izleyin.", "1. Kurtuluş Savaşı hazırlık dönemi\n2. Kongreler",
        ).forEach { assertEquals(it, DocumentType.NONE, read(it).type) }
    }

    @Test
    fun whatIsNotThereStaysEmpty() {
        val facts = read("Fatura\nElektrik\nÖdenecek tutar 412,30 TL")
        assertEquals(41230L, facts.totalMinor)
        assertEquals(Spending.BILLS, facts.spending)
        assertNull(facts.day)
        assertNull(facts.reference)
        assertNull(facts.taxMinor)
        // A receipt is not from the future; the date was misread.
        assertNull(read("Fiş No 1\nTarih 03.12.2036\nToplam 10,00").day)
    }

    @Test
    fun aBirthdayIsNotTheDateOfAPassport() {
        val facts = read("REPUBLIC OF TÜRKİYE PASSPORT\nDate of birth 04.05.1988\nNationality TUR\nValid until 11.09.2031")
        assertEquals(DocumentType.IDENTITY, facts.type)
        assertEquals(LocalDate.of(2031, 9, 11), facts.endDay)
        assertNull(facts.day)
        assertNull(facts.merchant)
    }

    @Test
    fun itemsSurviveStorage() {
        val items = listOf(LineItem("Süt\t1 L", 4250), LineItem("Poşet", null))
        assertEquals(listOf(LineItem("Süt 1 L", 4250), LineItem("Poşet", null)), DocumentReader.readItems(DocumentReader.writeItems(items)))
    }

    @Test
    fun aLineWithAPriceIsNotTheShop() {
        val order = DocumentReader.read("Sipariş özeti\nSipariş No 90417\nKablosuz Kulaklık 1.899,00 TL\nToplam 1.899,00 TL", null, null, LocalDate.of(2026, 12, 20))
        assertEquals(DocumentType.ORDER, order.type)
        assertEquals(null, order.merchant)
        assertEquals(189_900L, order.totalMinor)
    }

    @Test
    fun aPageAboutSomethingIsNotADocument() {
        listOf(
            "En iyi oteller\nDeniz manzaralı otel ve oda seçenekleri\nMisafir yorumları",
            "Uçuşlarda yeni dönem\nHavalimanı ve kapı değişiklikleri yolcu beklentilerini artırdı",
            "Konser salonunda sahne yenilendi",
            "Our hotel guide: check in, check out and room tips",
        ).forEach { assertEquals(it, DocumentType.NONE, DocumentReader.read(it, null, null, LocalDate.of(2026, 3, 1)).type) }
    }

    @Test
    fun aGateMakesABoardingPass() {
        assertEquals(DocumentType.FLIGHT, DocumentReader.read("Boarding pass\nGate B42", null, null, LocalDate.of(2026, 3, 1)).type)
        assertEquals(DocumentType.FLIGHT, DocumentReader.read("Biniş kartı\nKoltuk: 14A", null, null, LocalDate.of(2026, 3, 1)).type)
    }

    @Test
    fun theClockOfThePhoneIsNotTheTimeOfTheFlight() {
        val facts = DocumentReader.read("21:07 VoLTE 64\nBİNİŞ KARTI\nUçuş no TK2408\n12.03.2026\nBiniş saati 14:35\nKapı 12", null, null, LocalDate.of(2026, 3, 1))
        assertEquals(DocumentType.FLIGHT, facts.type)
        assertEquals(14 * 60 + 35, facts.minute)
    }
}
