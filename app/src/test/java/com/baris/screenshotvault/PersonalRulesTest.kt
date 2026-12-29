package com.baris.screenshotvault

import com.baris.screenshotvault.core.category.AppHints
import com.baris.screenshotvault.core.category.FiledImage
import com.baris.screenshotvault.core.category.FormatDetector
import com.baris.screenshotvault.core.category.PersonalRules
import com.baris.screenshotvault.core.text.StatusBar
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalRulesTest {
    private val food = CatalogCategory.FOOD.id
    private val work = CatalogCategory.WORK_EDUCATION.id

    private fun filed(head: String, category: Long, sub: Long? = null, name: String = "1.png") = FiledImage(name, head, category, sub)

    @Test
    fun twoAlikeMakeAHabitAndOneDoesNot() {
        val first = filed("09:41 82%\nPazar Listem\nsüt", food)
        assertTrue(PersonalRules.learn(listOf(first)).isEmpty)
        val rules = PersonalRules.learn(listOf(first, filed("Pazar listem\nekmek", food)))
        assertEquals(PersonalRules.Choice(food, null), rules.choiceFor("9.png", "PAZAR LİSTEM\nyumurta"))
        assertNull(rules.choiceFor("9.png", "Başka bir liste\nyumurta"))
    }

    @Test
    fun anExceptionEndsTheHabit() {
        val alike = listOf(filed("Günlük plan\na", work), filed("Günlük plan\nb", work))
        assertTrue(PersonalRules.learn(alike + filed("Günlük plan\nc", food)).isEmpty)
    }

    @Test
    fun theSubcategoryIsOnlyKeptWhenAllAgreeOnIt() {
        val meeting = Subcategory.WORK_EDUCATION_MEETING.id
        val same = PersonalRules.learn(listOf(filed("Günlük plan\na", work, meeting), filed("Günlük plan\nb", work, meeting)))
        assertEquals(meeting, same.choiceFor("", "Günlük plan")?.subcategoryId)
        val mixed = PersonalRules.learn(listOf(filed("Günlük plan\na", work, meeting), filed("Günlük plan\nb", work)))
        assertEquals(PersonalRules.Choice(work, null), mixed.choiceFor("", "Günlük plan"))
    }

    @Test
    fun aWebsiteAndAnAppAreRememberedToo() {
        val site = PersonalRules.learn(listOf(filed("www.lezzet.example.com/1\n12 tarif", food), filed("https://lezzet.example.com/2\n7 tarif", food)))
        assertEquals(food, site.choiceFor("", "lezzet.example.com\n99")?.categoryId)
        fun shot(n: Int) = "Screenshot_2026010${n}_101010_Notlarim.png"
        val two = (1..2).map { filed("1$it", work, name = shot(it)) }
        assertTrue(PersonalRules.learn(two).isEmpty)
        assertEquals(work, PersonalRules.learn(two + filed("13", work, name = shot(3))).choiceFor(shot(4), "14")?.categoryId)
    }

    @Test
    fun anAddressOfAPersonIsNoWebsite() {
        assertTrue(PersonalRules.learn(listOf(filed("1 ali@example.com", work), filed("2 veli@example.com", work))).isEmpty)
    }

    @Test
    fun theNameOfAScreenshotCanNameTheApp() {
        assertEquals(CatalogCategory.SOCIAL, AppHints.of("Screenshot_20261203_101112_Instagram.jpg")?.category)
        assertEquals(Subcategory.SOCIAL_CHAT, AppHints.of("Screenshot_2026-12-03-10-11-12-123_com.whatsapp.jpg")?.subcategory)
        assertNull(AppHints.of("Screenshot_20261203_101112_Chrome.jpg"))
        assertNull(AppHints.of("Screenshot_20261203-101112.png"))
        // Only screenshots carry the name of an app: this is a photo of a thing.
        assertNull(AppHints.of("instagram.jpg"))
    }

    @Test
    fun theClockAtTheTopIsNotPartOfTheText() {
        assertEquals(listOf("Merhaba"), StatusBar.removed(listOf("21:07 VoLTE 64", "Merhaba")))
        assertEquals(listOf("Merhaba"), StatusBar.removed(listOf("9:41 AM", "Merhaba")))
        assertEquals(listOf("21:07"), StatusBar.removed(listOf("21:07")))
        assertEquals(listOf("21:07 toplantı başlıyor", "Merhaba"), StatusBar.removed(listOf("21:07 toplantı başlıyor", "Merhaba")))
    }

    @Test
    fun aPictureInTheShapeOfAScreenIsAScreenshot() {
        fun format(mime: String, width: Int, height: Int, exif: Boolean = false) = FormatDetector.detect("1000012345", mime, exif, false, width, height)
        assertEquals(ContentFormat.SCREENSHOT, format("image/png", 1080, 2400))
        assertEquals(ContentFormat.SCREENSHOT, format("image/jpeg", 1080, 2340))
        assertEquals(ContentFormat.UNKNOWN, format("image/jpeg", 1500, 2000))
        assertEquals(ContentFormat.UNKNOWN, format("image/png", 1000, 1000))
        assertEquals(ContentFormat.CAMERA_PHOTO, format("image/jpeg", 1080, 2340, exif = true))
    }
}
