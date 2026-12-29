package com.baris.screenshotvault

import com.baris.screenshotvault.core.export.Csv
import com.baris.screenshotvault.core.insight.Redactor
import com.baris.screenshotvault.core.insight.SensitiveKind
import com.baris.screenshotvault.core.insight.WordBox
import com.baris.screenshotvault.core.share.Outbox
import com.baris.screenshotvault.core.export.JpegPdf
import java.io.ByteArrayOutputStream
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportTest {
    private val turkish = Locale.forLanguageTag("tr-TR")

    @Test
    fun aTableOpensAsTheLanguageExpects() {
        val tr = Csv(turkish)
        assertEquals("\uFEFFTarih;Tutar\r\n01.03.2026;1234,50\r\n", tr.row("Tarih", "Tutar").row("01.03.2026", tr.money(123_450)).toString())
        val us = Csv(Locale.US)
        assertEquals("\uFEFF\"A, B\",-0.05\r\n", us.row("A, B", us.money(-5)).toString())
    }

    @Test
    fun whatAPictureSaysNeverBecomesAFormula() {
        val csv = Csv(Locale.US).row("=HYPERLINK(\"x\")", "+90 555", "@a", "-1", "say \"hi\"", null).toString()
        assertEquals("\uFEFF\"'=HYPERLINK(\"\"x\"\")\",'+90 555,'@a,-1,\"say \"\"hi\"\"\",\r\n", csv)
    }

    private fun line(vararg words: String) = words.mapIndexed { index, word -> WordBox(word, index * 100, 0, index * 100 + 90, 20) }

    @Test
    fun onlyTheWordsOfANumberAreCovered() {
        val found = Redactor.find(
            listOf(
                line("Alıcı:", "Ali", "Kaya"),
                line("IBAN", "TR33", "0006", "1005", "1978", "6457", "8413", "26"),
                line("Kart", "4242", "4242", "4242", "4242", "12/29"),
                line("Bana", "ali@example.com", "yaz"),
            ),
        )
        assertEquals(setOf(SensitiveKind.IBAN, SensitiveKind.CARD, SensitiveKind.EMAIL), found.keys)
        assertEquals((4..10).toSet(), found[SensitiveKind.IBAN])
        assertEquals((12..15).toSet(), found[SensitiveKind.CARD])
        assertEquals(setOf(18), found[SensitiveKind.EMAIL])
    }

    @Test
    fun anAddressIsCoveredAsAWholeLine() {
        val found = Redactor.find(listOf(line("Teslimat"), line("Atatürk", "Mah.", "Gül", "Sok.", "No:5", "Kadıköy")))
        assertEquals((1..6).toSet(), found[SensitiveKind.ADDRESS])
        assertTrue(Redactor.find(listOf(line("Toplam", "250,00", "TL"))).isEmpty())
    }

    @Test
    fun aNameCannotLeadOutOfTheOutbox() {
        assertEquals("passwd", Outbox.clean("../../etc/passwd"))
        assertEquals("Ekran Görüntüsü _1_.png", Outbox.clean("Ekran Görüntüsü (1).png"))
        assertEquals("image", Outbox.clean(".."))
        assertEquals("image", Outbox.clean(""))
    }

    @Test
    fun coveredNeighboursLeaveNoGap() {
        val lines = listOf(line("Kart", "4242", "4242", "son"), line("a", "b"))
        val masks = Redactor.masks(lines, setOf(1, 2, 5))
        assertEquals(2, masks.size)
        assertTrue(masks[0].left < 100 && masks[0].right > 290 && masks[0].right < 300)
        assertEquals(98, masks[1].left)
        assertTrue(Redactor.masks(lines, emptySet()).isEmpty())
    }

    /** Checks the parts a reader depends on: every object is where the table at the end says. */
    @Test
    fun thePdfPointsToItsOwnParts() {
        val bytes = ByteArrayOutputStream().also { out ->
            JpegPdf(out).use { pdf ->
                pdf.page(ByteArray(500) { it.toByte() }, 1080, 2400)
                pdf.page(ByteArray(3) { 1 }, 400, 100)
            }
        }.toByteArray()
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue(text.startsWith("%PDF-1.4\n"))
        assertTrue("/Count 2/Kids[5 0 R 8 0 R]" in text)
        val table = text.substringAfter("startxref\n").substringBefore("\n").toInt()
        assertTrue(text.startsWith("xref\n0 9\n", table))
        val entries = text.substring(table).lines().drop(3).takeWhile { it.endsWith(" n ") }
        assertEquals(8, entries.size)
        entries.forEachIndexed { index, entry -> assertTrue(entry, text.startsWith("${index + 1} 0 obj\n", entry.take(10).toInt())) }
    }

    @Test
    fun aNumberReadWithAMistakeIsCoveredToo() {
        fun covered(vararg words: String) = Redactor.find(listOf(line(*words))).values.flatten().toSet()
        assertEquals("cut off at the edge", (1..6).toSet(), covered("IBAN", "DE89", "3704", "0044", "0532", "0130", "0"))
        assertEquals("a letter for a digit", (0..5).toSet(), covered("DE8B", "3704", "0O44", "0532", "0130", "00"))
        assertEquals("after the word", (1..3).toSet(), covered("IBAN:", "TR3", "0006", "1005"))
        assertEquals("a wrong digit in a card", (0..3).toSet(), covered("4242", "4242", "4242", "4241"))
        assertTrue(covered("Sipariş", "48213", "Toplam", "1.250,00", "TL", "12.03.2026", "14:22").isEmpty())
        assertTrue(covered("IBAN", "gönderir", "misin").isEmpty())
    }
}
