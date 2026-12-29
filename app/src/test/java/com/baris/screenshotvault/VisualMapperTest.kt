package com.baris.screenshotvault

import com.baris.screenshotvault.core.category.VisualConcept
import com.baris.screenshotvault.core.category.VisualMapper
import com.baris.screenshotvault.domain.model.Subcategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualMapperTest {
    @Test
    fun aClearLabelGivesTagAndSubcategory() {
        val found = VisualMapper.map(listOf("cat" to 0.92f, "pet" to 0.95f))
        assertEquals(Subcategory.PEOPLE_PETS_PET, found.subcategory)
        assertEquals(listOf("visual_pet", "visual_cat"), found.tags.map { it.key })
    }

    @Test
    fun weakLabelsAreRejected() {
        val found = VisualMapper.map(listOf("food" to 0.6f, "sky" to 0.99f))
        assertTrue(found.tags.isEmpty())
        assertNull(found.subcategory)
    }

    @Test
    fun twoEquallyLikelyCategoriesGiveNone() {
        val found = VisualMapper.map(listOf("food" to 0.86f, "dog" to 0.84f))
        assertNull(found.subcategory)
        assertEquals(2, found.tags.size)
    }

    @Test
    fun paperIsOnlyATag() {
        val found = VisualMapper.map(listOf("paper" to 0.97f))
        assertNull(found.subcategory)
        assertEquals(listOf("visual_document"), found.tags.map { it.key })
    }

    @Test
    fun aReceiptAndAPassportAreKnownForWhatTheyAre() {
        assertEquals(Subcategory.RECEIPTS_MARKET_RECEIPT, VisualMapper.map(listOf("receipt" to 0.9f, "paper" to 0.8f)).subcategory)
        val passport = VisualMapper.map(listOf("passport" to 0.88f))
        assertEquals(Subcategory.DOCUMENTS_IDENTITY, passport.subcategory)
        assertEquals(setOf("visual_identity", "visual_document"), passport.tags.map { it.key }.toSet())
    }

    @Test
    fun thingsAreTaggedButNotFiled() {
        val shoe = VisualMapper.map(listOf("shoe" to 0.95f, "building" to 0.75f))
        assertNull(shoe.subcategory)
        assertEquals(listOf("visual_product", "visual_building"), shoe.tags.map { it.key })
    }

    @Test
    fun aSelfieIsMoreTellingThanAPerson() {
        val found = VisualMapper.map(listOf("person" to 0.93f, "selfie" to 0.85f))
        assertEquals(Subcategory.PEOPLE_PETS_SELFIE, found.subcategory)
    }

    @Test
    fun aPictureOfAScreenSaysSo() {
        assertEquals(0.9f, VisualMapper.map(listOf("screenshot" to 0.7f, "screenshot" to 0.9f)).screenshot, 0f)
        val photo = VisualMapper.map(listOf("food" to 0.9f))
        assertEquals(0f, photo.screenshot, 0f)
        assertEquals(Subcategory.FOOD_FOOD_PHOTO, photo.subcategory)
    }

    @Test
    fun twoLabelsOfOneKindSupportEachOther() {
        assertNull(VisualMapper.map(listOf("beach" to 0.75f)).subcategory)
        assertEquals(Subcategory.NATURE_LANDSCAPE, VisualMapper.map(listOf("beach" to 0.75f, "lake" to 0.72f)).subcategory)
        // The same label on two tiles is one piece of evidence.
        assertNull(VisualMapper.map(listOf("beach" to 0.75f, "beach" to 0.74f)).subcategory)
    }

    @Test
    fun occasionsPlacesAndSportsHaveTheirOwnPlace() {
        assertEquals(Subcategory.PEOPLE_PETS_EVENT, VisualMapper.map(listOf("person" to 0.9f, "bride" to 0.85f)).subcategory)
        assertEquals(Subcategory.TRAVEL_PLACE, VisualMapper.map(listOf("castle" to 0.88f)).subcategory)
        assertEquals(Subcategory.ENTERTAINMENT_SPORT, VisualMapper.map(listOf("soccer" to 0.9f)).subcategory)
    }

    @Test
    fun everyConceptKeyCarriesThePrefix() {
        assertTrue(VisualConcept.entries.all { it.key.startsWith("visual_") })
    }
}
