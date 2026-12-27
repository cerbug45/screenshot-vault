package com.baris.screenshotvault

import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.SensitiveKind
import com.baris.screenshotvault.core.insight.SensitiveScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every number in here is made up or a published example; those with a check digit fit it. */
class SensitiveScannerTest {
    private fun kinds(text: String, type: DocumentType = DocumentType.NONE, chat: Boolean = false) =
        SensitiveScanner.scan(text, type, chat).map { it.kind to it.value }

    @Test
    fun numbersWithACheckDigitAreFoundAnywhere() {
        assertEquals(listOf(SensitiveKind.IBAN to "TR33 0006 1005 1978 6457 8413 26"), kinds("Gönder TR33 0006 1005 1978 6457 8413 26 hemen"))
        assertEquals(listOf(SensitiveKind.IBAN to "DE89370400440532013000"), kinds("IBAN: DE89370400440532013000"))
        assertEquals(listOf(SensitiveKind.CARD to "4242 4242 4242 4242"), kinds("Kart 4242 4242 4242 4242 12/29"))
        assertEquals(listOf(SensitiveKind.IDENTITY to "10000000146"), kinds("10000000146"))
        assertEquals(listOf(SensitiveKind.IDENTITY to "12345678Z"), kinds("DNI 12345678Z"))
    }

    @Test
    fun aWrongCheckDigitIsJustANumber() {
        assertTrue(kinds("TR34 0006 1005 1978 6457 8413 26").isEmpty())
        assertTrue(kinds("4242 4242 4242 4241").isEmpty())
        assertTrue(kinds("Sipariş 10000000147").isEmpty())
        assertTrue(kinds("Takip no 7340 1129 8844 5521 003").isEmpty())
    }

    @Test
    fun otherNumbersNeedAWordThatSaysWhatTheyAre() {
        assertEquals(SensitiveKind.PASSPORT, kinds("Pasaport No: U12345678").single().first)
        assertEquals(SensitiveKind.LICENCE, kinds("SÜRÜCÜ BELGESİ\nNo 123456").single().first)
        assertEquals(SensitiveKind.BANK_ACCOUNT, kinds("Hesap No: 1234 5678901").single().first)
        assertTrue(kinds("Ürün kodu U12345678").isEmpty())
        assertTrue(kinds("Toplam 12345678901").isEmpty())
    }

    @Test
    fun contactsAndAddresses() {
        val found = kinds("Tel: 0532 123 45 67\nada@example.com\nGül Mah. Lale Sok. No: 12/3 34000 İstanbul").toMap()
        assertEquals("0532 123 45 67", found[SensitiveKind.PHONE])
        assertEquals("ada@example.com", found[SensitiveKind.EMAIL])
        assertEquals("Gül Mah. Lale Sok. No: 12/3 34000 İstanbul", found[SensitiveKind.ADDRESS])
        assertEquals(SensitiveKind.ADDRESS, kinds("221 Baker Street, London 10115").single().first)
        assertEquals(SensitiveKind.ADDRESS, kinds("Hauptstrasse 5, 10115 Berlin").single().first)
        assertTrue(kinds("Sokak lezzetleri rehberi").isEmpty())
        assertTrue(kinds("Toplantı 12.12.2026 15:00").isEmpty())
    }

    @Test
    fun documentsAndChatsAreKindsOfTheirOwn() {
        assertEquals(listOf(SensitiveKind.PRESCRIPTION to ""), kinds("Reçete", DocumentType.PRESCRIPTION))
        assertEquals(listOf(SensitiveKind.CHAT to ""), kinds("Merhaba", chat = true))
        assertEquals(listOf(SensitiveKind.IDENTITY to ""), kinds("Kimlik kartı", DocumentType.IDENTITY))
    }

    @Test
    fun aMaskedValueShowsOnlyItsEnd() {
        assertEquals("•••• 1326", SensitiveScanner.masked("TR33 0006 1005 1978 6457 8413 26"))
        assertEquals("a•••@example.com", SensitiveScanner.masked("ada@example.com"))
        assertFalse(SensitiveScanner.scan("4242 4242 4242 4242").toString().contains("4242"))
    }
}
