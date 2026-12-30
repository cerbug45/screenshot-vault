package com.baris.screenshotvault

import com.baris.screenshotvault.core.category.AnalysisFusion
import com.baris.screenshotvault.core.category.FusedCategory
import com.baris.screenshotvault.core.category.TextJudge
import com.baris.screenshotvault.core.vision.InnerPictures
import com.baris.screenshotvault.core.vision.StoredLabels
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InnerPicturesTest {
    private val width = 360
    private val height = 780
    private val random = Random(7)

    /** A white page with grey lines of text. */
    private fun page() = IntArray(width * height) { at ->
        val x = at % width
        val y = at / width
        if (y % 20 in 6..13 && x in 20..300 && (x / 3 + y) % 3 == 0) 0xFF404040.toInt() else -1
    }

    /** Colours that run into each other, as in a photo. */
    private fun IntArray.paint(left: Int, top: Int, right: Int, bottom: Int) {
        for (y in top until bottom) for (x in left until right) {
            fun part(base: Int) = (base + random.nextInt(-24, 24)).coerceIn(0, 255)
            this[y * width + x] = (255 shl 24) or (part(80 + x % 120) shl 16) or (part(60 + y % 140) shl 8) or part((x + y) % 200)
        }
    }

    @Test
    fun textHasNoPictures() = assertTrue(InnerPictures.find(page(), width, height).isEmpty())

    @Test
    fun picturesAreFoundLargestFirst() {
        val pixels = page().apply {
            paint(24, 120, 120, 216)
            paint(24, 300, 336, 540)
        }
        val found = InnerPictures.find(pixels, width, height)
        assertEquals(2, found.size)
        assertEquals(listOf(24, 300, 336, 540), found[0].run { listOf(left, top, right, bottom) })
        assertEquals(listOf(24, 120, 120, 216), found[1].run { listOf(left, top, right, bottom) })
    }

    @Test
    fun iconsAndPlainAreasAreNotPictures() {
        val pixels = page().apply {
            paint(24, 120, 60, 156)
            for (y in 300 until 540) for (x in 24 until 336) this[y * width + x] = 0xFF2266CC.toInt()
        }
        assertTrue(InnerPictures.find(pixels, width, height).isEmpty())
    }

    @Test
    fun onlyTheLargestAreKept() {
        val pixels = page().apply { repeat(6) { paint(24, 12 + it * 120, 96 + it * 24, 84 + it * 120) } }
        val found = InnerPictures.find(pixels, width, height)
        assertEquals(InnerPictures.MOST, found.size)
        assertEquals(96 + 5 * 24, found[0].right)
    }

    @Test
    fun aScreenKeepsWhatItsPicturesShowApartFromWhatItIs() {
        val stored = StoredLabels.writeScreen(listOf("food" to 0.94f, "food" to 0.7f, "hand" to 0.3f), 62)
        assertEquals("@food:94 @share:62", stored)
        assertEquals(listOf("food" to 94), StoredLabels.inside(stored))
        assertEquals(listOf("food" to 94), StoredLabels.seen(stored))
        assertTrue(StoredLabels.read(stored).isEmpty())
        assertEquals(listOf("food"), StoredLabels.sure(stored, 80))
        assertTrue(StoredLabels.fills(stored))
        assertFalse(StoredLabels.fills(StoredLabels.writeScreen(listOf("food" to 0.94f), 30)))
        assertEquals("@share:0", StoredLabels.writeScreen(emptyList(), 0))
        // A photo is as it always was.
        assertEquals(listOf("food" to 94), StoredLabels.seen("food:94"))
        assertTrue(StoredLabels.inside("food:94").isEmpty())
        assertFalse(StoredLabels.fills("food:94"))
    }

    private fun judge(text: String, vararg inside: Pair<String, Int>) =
        CatalogCategory.fromId(TextJudge.Plain.judge("Screenshot_1.png", text, inside.toList()).category.categoryId)

    @Test
    fun aPictureSettlesWhatAFewWordsLeaveOpen() {
        assertNull(judge("Meals\nMonday\nPizza"))
        assertEquals(CatalogCategory.FOOD, judge("Meals\nMonday\nPizza", "food" to 95, "cuisine" to 89))
    }

    @Test
    fun aPictureSaysNothingByItself() {
        assertNull(judge("Monday\nNext\nBack", "food" to 95))
        assertNull(judge("", "food" to 95))
    }

    @Test
    fun aPictureNeverTakesBackWhatTheTextSays() {
        val chat = "Ayşe\nçevrimiçi\nNeredesin? 14:02\nGeliyorum 14:03 ✓✓\nMesaj yaz"
        assertEquals(CatalogCategory.SOCIAL, judge(chat))
        assertEquals(CatalogCategory.SOCIAL, judge(chat, "food" to 97, "meal" to 95, "shoe" to 92))
    }

    @Test
    fun aScreenThatIsHardlyMoreThanOnePictureIsFiledByIt() {
        val none = FusedCategory(null, null, null)
        val story = StoredLabels.writeScreen(listOf("dog" to 0.96f), 71)
        assertTrue(AnalysisFusion.isOnePicture(story, "20:14\nBugün parkta"))
        assertFalse(AnalysisFusion.isOnePicture(story, "one two three four five six seven eight nine ten"))
        assertFalse(AnalysisFusion.isOnePicture(StoredLabels.writeScreen(listOf("dog" to 0.96f), 30), ""))
        assertFalse(AnalysisFusion.isOnePicture("dog:96", ""))
        val dog = Subcategory.PEOPLE_PETS_PET
        assertEquals(dog.id, AnalysisFusion.fuse(none, dog.id, 0.96f, ContentFormat.SCREENSHOT, isOnePicture = true).subcategoryId)
        assertNull(AnalysisFusion.fuse(none, dog.id, 0.96f, ContentFormat.SCREENSHOT).subcategoryId)
        val said = FusedCategory(CatalogCategory.SOCIAL.id, null, 0.5f)
        assertEquals(said, AnalysisFusion.fuse(said, dog.id, 0.96f, ContentFormat.SCREENSHOT, isOnePicture = true))
    }
}
