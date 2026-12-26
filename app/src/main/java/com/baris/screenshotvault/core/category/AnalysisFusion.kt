package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory

data class FusedCategory(val categoryId: Long?, val subcategoryId: Long?, val confidence: Float?)

/**
 * Decides one category from what the text says and what the image shows. Text normally wins. What the image shows
 * fills gaps, never for a screenshot or a scan: a screen showing a picture of food is not a photo of food.
 */
object AnalysisFusion {
    /** Below this the text decision rests on very little (one strong term scores 0.6). */
    private const val WEAK_TEXT = 0.65f
    private const val STRONG_VISUAL = 0.90f

    fun fuse(text: FusedCategory, visualSubcategoryId: Long?, visualConfidence: Float?, format: ContentFormat): FusedCategory {
        val seen = Subcategory.fromId(visualSubcategoryId) ?: return text
        if (format == ContentFormat.SCREENSHOT || format == ContentFormat.SCAN) return text
        val visual = FusedCategory(seen.category.id, seen.id, visualConfidence)
        return when {
            text.categoryId == null -> visual
            text.categoryId == visual.categoryId ->
                if (text.subcategoryId == null) text.copy(subcategoryId = seen.id) else text
            format == ContentFormat.CAMERA_PHOTO && (visualConfidence ?: 0f) >= STRONG_VISUAL &&
                (text.confidence ?: 0f) < WEAK_TEXT -> visual
            else -> text
        }
    }
}
