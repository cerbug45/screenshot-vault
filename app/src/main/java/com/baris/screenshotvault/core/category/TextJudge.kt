package com.baris.screenshotvault.core.category

/** What the text and the name of an image say about its category. [isLearned]: the user has filed others like it there. */
data class Judgement(val category: FusedCategory, val tags: List<AutoTag> = emptyList(), val isLearned: Boolean = false)

/** Decides on a category from everything but the picture itself. */
fun interface TextJudge {
    fun judge(fileName: String, text: String): Judgement

    companion object {
        /** By the built-in rules alone. */
        val Plain = TextJudge { fileName, text ->
            val found = CategoryClassifier.classify(text, AppHints.of(fileName))
            Judgement(FusedCategory(found.category?.id, found.subcategory?.id, found.confidence), found.tags)
        }
    }
}
