package com.baris.screenshotvault

import com.baris.screenshotvault.core.category.TextJudge
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory
import org.junit.Assert.assertTrue
import org.junit.Test

/** Holds the rules to what they have reached. The texts are invented; how well real pictures do can only be seen on real pictures. */
class CategoryCorpusTest {
    private class Result(val right: Int, val wrong: Int, val missed: Int, val leftAlone: Float, val wrongTexts: List<String>) {
        val precision = right.toFloat() / (right + wrong)
        val recall = right.toFloat() / (right + wrong + missed)
        override fun toString() = "precision $precision recall $recall left alone $leftAlone wrong $wrongTexts"
    }

    private fun measure(name: String): Result {
        var right = 0
        var missed = 0
        var none = 0
        var noneKept = 0
        val wrong = mutableListOf<String>()
        checkNotNull(javaClass.classLoader?.getResource(name)).readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }.forEach { line ->
            val (category, _, _, file, text) = line.split('|', limit = 5)
            val found = TextJudge.Plain.judge(file, text.replace('⏎', '\n'), emptyList()).category.categoryId
            if (category == "none") {
                none++
                if (found == null) noneKept++ else wrong += line
            } else when (found) {
                CatalogCategory.entries.first { it.key == category }.id -> right++
                null -> missed++
                else -> wrong += line
            }
        }
        return Result(right, wrong.size - (none - noneKept), missed, noneKept.toFloat() / none, wrong)
    }

    @Test
    fun theTextsTheRulesWereWrittenWith() {
        val result = measure("category_corpus.txt")
        assertTrue(result.toString(), result.precision >= 0.98f && result.recall >= 0.97f && result.leftAlone >= 0.95f)
    }

    /** A wrong category is worse than none, so precision is held higher than recall. */
    @Test
    fun textsTheRulesHaveNotSeen() {
        val result = measure("category_blind.txt")
        assertTrue(result.toString(), result.precision >= 0.95f && result.recall >= 0.80f && result.leftAlone >= 0.95f)
    }

    /** Rows of app screens, which hardly say what they are, and screens that look like them but belong nowhere. */
    @Test
    fun screensOfApps() {
        val result = measure("category_screens.txt")
        assertTrue(result.toString(), result.precision == 1f && result.recall == 1f && result.leftAlone == 1f)
    }

    /** Text comes from anywhere, and no line of it may keep the queue waiting. */
    @Test(timeout = 10_000)
    fun oneEndlessLineIsReadInTime() {
        listOf("a ".repeat(10_000), "12:30 ".repeat(3_400), "ab-1:2 ".repeat(2_900), "@a.b ".repeat(4_000), "1,5 km ".repeat(2_900), "%".repeat(20_000)).forEach {
            TextJudge.Plain.judge("Screenshot_1.png", it, emptyList())
        }
    }

    @Test
    fun theCorpusCoversEverySubcategoryThatTextCanTell() {
        val known = checkNotNull(javaClass.classLoader?.getResource("category_corpus.txt")).readText().lines()
            .filter { !it.startsWith("#") && it.contains('|') }.map { it.split('|')[1] }.toSet()
        // What only the picture shows.
        val pictures = setOf(
            Subcategory.PEOPLE_PETS_SELFIE, Subcategory.PEOPLE_PETS_PEOPLE, Subcategory.NATURE_LANDSCAPE, Subcategory.FOOD_FOOD_PHOTO,
            Subcategory.SOCIAL_MEME,
        ).map { it.key }.toSet()
        assertTrue((Subcategory.entries.map { it.key }.toSet() - known - pictures).toString(), known.containsAll(Subcategory.entries.map { it.key }.toSet() - pictures))
    }
}
