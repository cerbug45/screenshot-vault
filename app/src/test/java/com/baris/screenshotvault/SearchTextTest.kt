package com.baris.screenshotvault

import com.baris.screenshotvault.core.text.SearchText
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchTextTest {
    private fun same(a: String, b: String) = assertEquals(SearchText.indexBody(a), SearchText.indexBody(b))

    @Test
    fun turkishCaseAndDottedI() {
        same("İSTANBUL", "istanbul")
        same("Istanbul", "istanbul")
        same("IŞIK", "ışık")
        same("ÇĞÖŞÜ çğöşü", "cgosu cgosu")
    }

    @Test
    fun resultDoesNotDependOnTheDeviceLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            assertEquals("invoice", SearchText.indexBody("INVOICE"))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun europeanAccents() {
        same("Straße Müller", "strasse muller")
        same("Élève français", "eleve francais")
        same("Año São città", "ano sao citta")
        // Composed and decomposed forms of the same text.
        same("e\u0301", "é")
    }

    @Test
    fun cyrillicKeepsShortIButFoldsYo() {
        same("Ёлка МОСКВА", "елка москва")
        assertEquals("йод", SearchText.indexBody("Йод"))
    }

    @Test
    fun arabicIgnoresVowelMarksAndHamzaForms() {
        same("مَرْحَبًا", "مرحبا")
        same("أحمد", "احمد")
        same("مــرحبا", "مرحبا")
    }

    @Test
    fun chineseAndJapaneseSplitIntoCharacters() {
        assertEquals("北 京 大 学", SearchText.indexBody("北京大学"))
        assertEquals("が っ こ う コ ー ヒ ー", SearchText.indexBody("がっこう コーヒー"))
        assertEquals("iphone 手 机", SearchText.indexBody("iPhone手机"))
    }

    @Test
    fun koreanAndHindiStayAsWords() {
        assertEquals("서울 날씨", SearchText.indexBody("서울 날씨"))
        assertEquals("हिन्दी भाषा", SearchText.indexBody("हिन्दी भाषा।"))
    }

    @Test
    fun queryTermsArePrefixesAndQuotesArePhrases() {
        assertEquals("\"total\"* AND \"pri\"*", SearchText.matchQuery("Total pri"))
        assertEquals("\"order number\"", SearchText.matchQuery("\"order number\""))
        assertEquals("\"order number\"", SearchText.matchQuery("“order number”"))
        assertEquals("\"北 京\"", SearchText.matchQuery("北京"))
    }

    @Test
    fun aTurkishQueryAlsoFindsOtherFormsOfAWord() {
        fun query(text: String) = SearchText.matchQuery(text, turkish = true)
        assertEquals("(\"faturalar\"* OR \"fatura\"*)", query("Faturalar"))
        assertEquals("(\"kitap\"* OR \"kitab\"*)", query("kitap"))
        assertEquals("(\"kitaplar\"* OR \"kitap\"* OR \"kitab\"*)", query("kitaplar"))
        assertEquals("\"odeme\"* AND (\"belgeleri\"* OR \"belge\"*)", query("ödeme belgeleri"))
        // Only plurals are cut, and never down to a few letters: these would find almost anything.
        assertEquals("\"toplum\"*", query("toplum"))
        assertEquals("\"evler\"*", query("evler"))
        // Quotes and other languages keep the word as it is.
        assertEquals("\"faturalar\"", query("\"faturalar\""))
        assertEquals("\"faturalar\"*", SearchText.matchQuery("faturalar"))
    }

    @Test
    fun emptyAndPunctuationOnlyQueriesSearchNothing() {
        listOf("", "   ", "\"", "\"\"", "*()-:^+", "...", "—").forEach { assertNull(it, SearchText.matchQuery(it)) }
    }

    @Test
    fun ftsSyntaxInInputIsTreatedAsText() {
        assertEquals("\"a\"* AND \"or\"* AND \"b\"*", SearchText.matchQuery("a OR b*"))
        assertEquals("\"body x\"*", SearchText.matchQuery("body:x"))
        assertEquals("\"unclosed\"*", SearchText.matchQuery("\"unclosed"))
    }
}
