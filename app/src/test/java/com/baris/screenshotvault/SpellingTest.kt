package com.baris.screenshotvault

import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.core.text.Spelling
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpellingTest {
    private val words = mapOf("fatura" to 5, "fayton" to 1, "sigorta" to 2, "rezervasyon" to 1, "kart" to 9)

    @Test
    fun oneSlipIsForgivenAndTwoInLongWords() {
        assertEquals("fatura", Spelling.nearest("fatuar", words))
        assertEquals("fatura", Spelling.nearest("fatra", words))
        assertEquals("sigorta", Spelling.nearest("sigotra", words))
        assertEquals("rezervasyon", Spelling.nearest("rezarvasion", words))
    }

    @Test
    fun shortWordsAndOtherWordsAreLeftAlone() {
        assertNull(Spelling.nearest("kat", words))
        assertNull(Spelling.nearest("fatura", words))
        assertNull(Spelling.nearest("bilgisayar", words))
    }

    @Test
    fun theLineWithTheWordIsShown() {
        assertEquals("Fatura No: 12", SearchText.snippet("Merhaba\nFatura No: 12\nToplam", listOf("fatur")))
        assertNull(SearchText.snippet("Merhaba", listOf("fatura")))
    }
}
