package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.core.vision.StoredLabels
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory

data class FusedCategory(val categoryId: Long?, val subcategoryId: Long?, val confidence: Float?)

/**
 * Decides one category from what the text says and what the image shows. Text normally wins. What the image shows
 * fills gaps, but not for a screenshot or a scan: a screen showing a picture of food is not a photo of food. There the
 * pictures count together with the text instead, see [PictureSigns]. Only a screen that is hardly more than one picture,
 * like a story or a photo opened in the gallery, is filed by what that picture shows.
 */
object AnalysisFusion {
    /** Below this the text decision rests on very little (one strong term scores 0.6). */
    private const val WEAK_TEXT = 0.65f
    private const val STRONG_VISUAL = 0.90f

    /** With this many words next to it, a picture is part of something else. */
    private const val MOST_WORDS = 8
    private val word = Regex("""\p{L}{3,}""")

    /** [labels] are those stored for a screen, [text] is what is written on it. */
    fun isOnePicture(labels: String?, text: String): Boolean =
        StoredLabels.fills(labels) && word.findAll(text).take(MOST_WORDS + 1).count() <= MOST_WORDS

    fun fuse(
        text: FusedCategory, visualSubcategoryId: Long?, visualConfidence: Float?, format: ContentFormat, isOnePicture: Boolean = false,
    ): FusedCategory {
        val seen = Subcategory.fromId(visualSubcategoryId) ?: return text
        if (format == ContentFormat.SCAN || (format == ContentFormat.SCREENSHOT && !(isOnePicture && text.categoryId == null))) return text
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
