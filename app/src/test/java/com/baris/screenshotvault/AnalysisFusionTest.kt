package com.baris.screenshotvault

import com.baris.screenshotvault.core.category.AnalysisFusion
import com.baris.screenshotvault.core.category.FusedCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory
import org.junit.Assert.assertEquals
import org.junit.Test

class AnalysisFusionTest {
    private val cat = Subcategory.PEOPLE_PETS_PET
    private val none = FusedCategory(null, null, null)
    private val weakShopping = FusedCategory(1, null, 0.6f)

    @Test
    fun theImageFillsAGapInAPhoto() {
        val fused = AnalysisFusion.fuse(none, cat.id, 0.9f, ContentFormat.UNKNOWN)
        assertEquals(FusedCategory(cat.category.id, cat.id, 0.9f), fused)
    }

    @Test
    fun aScreenshotIsNeverCategorisedByItsPicture() {
        assertEquals(none, AnalysisFusion.fuse(none, cat.id, 0.99f, ContentFormat.SCREENSHOT))
    }

    @Test
    fun onlyAVerySurePhotoOverridesWeakText() {
        assertEquals(cat.id, AnalysisFusion.fuse(weakShopping, cat.id, 0.95f, ContentFormat.CAMERA_PHOTO).subcategoryId)
        assertEquals(weakShopping, AnalysisFusion.fuse(weakShopping, cat.id, 0.85f, ContentFormat.CAMERA_PHOTO))
        assertEquals(weakShopping, AnalysisFusion.fuse(weakShopping, cat.id, 0.95f, ContentFormat.UNKNOWN))
    }
}
