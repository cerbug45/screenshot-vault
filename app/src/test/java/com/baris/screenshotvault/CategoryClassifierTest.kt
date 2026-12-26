package com.baris.screenshotvault

import com.baris.screenshotvault.core.category.CategoryClassifier.classify
import com.baris.screenshotvault.domain.model.Category
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryClassifierTest {
    @Test
    fun turkishReceipt() = assertEquals(
        Category.RECEIPTS,
        classify("MARKET A.Ş.\nVERGİ DAİRESİ: Kadıköy\nSATIŞ FİŞİ\nTOPLAM KDV 12,50\nNAKİT 150,00"),
    )

    @Test
    fun turkishCaseAndAccentsDoNotMatter() {
        listOf("FATURA NO: 123", "fatura no 123", "Fatura No.123").forEach {
            assertEquals(Category.RECEIPTS, classify(it))
        }
        assertEquals(Category.SHOPPING, classify("SİPARİŞİNİZ KARGOYA VERİLDİ"))
        assertEquals(Category.FOOD, classify("YAPILIŞI: soğanları doğrayın"))
    }

    @Test
    fun englishShopping() = assertEquals(
        Category.SHOPPING,
        classify("Your order\nAdd to cart\nFree shipping on this product"),
    )

    @Test
    fun otherCategories() {
        assertEquals(Category.TRAVEL, classify("Boarding pass Gate B42 Flight number TK1980"))
        assertEquals(Category.SOCIAL, classify("1.204 followers · 87 following"))
        assertEquals(Category.WORK_EDUCATION, classify("Toplantı daveti: proje sunumu"))
        assertEquals(Category.DOCUMENTS, classify("KİRA SÖZLEŞMESİ madde 1 imza"))
        assertEquals(Category.TECHNOLOGY, classify("java.lang.NullPointerException stack trace"))
    }

    @Test
    fun theHigherScoreWins() {
        // One strong travel phrase against several shopping terms.
        assertEquals(Category.SHOPPING, classify("check-in sepete ekle kargo indirim kupon"))
        assertEquals(Category.TRAVEL, classify("boarding pass, flight, airport; price"))
    }

    @Test
    fun aTieGoesToTheEarlierRule() = assertEquals(Category.RECEIPTS, classify("boarding pass invoice number"))

    @Test
    fun repeatingOneWeakWordIsNotConfidence() = assertEquals(Category.OTHER, classify("total total total total"))

    @Test
    fun nothingRecognisedIsOther() {
        listOf("", "   ", "!!! ??? ...", "Merhaba, nasılsın?", "🙂🙂", "x".repeat(100_000)).forEach {
            assertEquals(Category.OTHER, classify(it))
        }
    }

    @Test
    fun lookalikeWordsDoNotMatch() {
        assertEquals(Category.OTHER, classify("for example, one example, proje"))
        assertEquals(Category.OTHER, classify("cookie cookies tarife bake"))
    }

    @Test
    fun phrasesNeedAdjacentWords() = assertEquals(Category.OTHER, classify("add this item to the cart later"))
}
