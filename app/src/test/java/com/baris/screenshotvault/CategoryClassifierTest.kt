package com.baris.screenshotvault

import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.core.category.FormatDetector
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CategoryClassifierTest {
    private fun category(text: String) = CategoryClassifier.classify(text).category

    @Test
    fun everyCategoryButOtherCanBeFound() {
        val examples = mapOf(
            CatalogCategory.SHOPPING to "Your order\nAdd to cart\nFree shipping on this product",
            CatalogCategory.RECEIPTS to "MARKET A.Ş.\nSATIŞ FİŞİ\nTOPLAM KDV 12,50\nNAKİT 150,00",
            CatalogCategory.TRAVEL to "Boarding pass Gate B42 Flight number TK1980",
            CatalogCategory.FOOD to "YAPILIŞI: soğanları doğrayın",
            CatalogCategory.SOCIAL to "1.204 followers · 87 following",
            CatalogCategory.WORK_EDUCATION to "Toplantı daveti: proje sunumu",
            CatalogCategory.DOCUMENTS to "KİRA SÖZLEŞMESİ madde 1 imza",
            CatalogCategory.TECHNOLOGY to "java.lang.NullPointerException stack trace",
            CatalogCategory.FINANCE to "Dekont IBAN TR33 0006 1005 1978 6457 8413 26",
            CatalogCategory.HEALTH to "Tahlil sonucu, referans aralığı",
            CatalogCategory.PEOPLE_PETS to "Düğün davetiyesi",
            CatalogCategory.NATURE to "Bitki bakımı",
            CatalogCategory.ENTERTAINMENT to "Spotify çalma listesi",
        )
        assertEquals(CatalogCategory.entries.toSet() - CatalogCategory.OTHER, examples.keys)
        examples.forEach { (expected, text) -> assertEquals(text, expected, category(text)) }
    }

    @Test
    fun subcategoryNeedsItsOwnEvidence() {
        assertEquals(Subcategory.RECEIPTS_BILL, CategoryClassifier.classify("FATURA NO: 123").subcategory)
        assertEquals(Subcategory.SHOPPING_SHIPPING, CategoryClassifier.classify("SİPARİŞİNİZ KARGOYA VERİLDİ").subcategory)
        assertNull(CategoryClassifier.classify("kdv receipt").subcategory)
    }

    @Test
    fun unclearTextHasNoCategory() {
        listOf(
            "", "!!! ??? ...", "Merhaba, nasılsın?", "x".repeat(100_000), "total total total total",
            "for example, one example, proje", "cookie cookies tarife bake", "add this item to the cart later",
            "boarding pass, gate; satış fişi, fiş no, kdv",
        ).forEach { assertNull(it, category(it)) }
    }

    @Test
    fun tagsDoNotDependOnAClearCategory() {
        val keys = CategoryClassifier.classify("boarding pass, gate; satış fişi, fiş no, kdv").tags.map { it.key }.toSet()
        assertEquals(setOf("topic_travel", "topic_receipts"), keys)
        assertEquals(
            setOf("has_link", "has_email", "has_amount", "has_date"),
            CategoryClassifier.classify("https://example.com a@b.co 250 TL 12.03.2026").tags.map { it.key }.toSet(),
        )
    }

    @Test
    fun formatNeedsEvidence() {
        fun format(name: String, mime: String = "image/jpeg", exif: Boolean = false) =
            FormatDetector.detect(name, mime, exif)
        assertEquals(ContentFormat.SCREENSHOT, format("Screenshot_2026.png"))
        assertEquals(ContentFormat.SCREENSHOT, format("Ekran Görüntüsü (1).png"))
        assertEquals(ContentFormat.SCAN, format("scan_001.jpg"))
        assertEquals(ContentFormat.CAMERA_PHOTO, format("IMG_1.jpg", exif = true))
        assertEquals(ContentFormat.GRAPHIC, format("a.gif", "image/gif"))
        assertEquals(ContentFormat.UNKNOWN, format("IMG_1.jpg"))
    }

    @Test
    fun screenshotsAreRecognisedByNameOrByLook() {
        fun format(name: String, exif: Boolean = false, screen: Boolean = false) =
            FormatDetector.detect(name, "image/png", exif, screen)
        listOf(
            "Ekran Resmi 2026-12-26.png", "Ekran Alıntısı.PNG", "Captura de tela 1.png", "Captura de ecrã 1.png",
            "Capture d’écran 1.png", "Tangkapan layar 1.png",
        ).forEach { assertEquals(it, ContentFormat.SCREENSHOT, format(it)) }
        // The photo picker passes on a number instead of the name, so only the picture can tell.
        assertEquals(ContentFormat.UNKNOWN, format("1000012345.png"))
        assertEquals(ContentFormat.SCREENSHOT, format("1000012345.png", screen = true))
        // A photo of a screen is still a photo.
        assertEquals(ContentFormat.CAMERA_PHOTO, format("1000012345.png", exif = true, screen = true))
    }
}
