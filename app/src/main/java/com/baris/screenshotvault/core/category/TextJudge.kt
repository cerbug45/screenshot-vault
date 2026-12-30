package com.baris.screenshotvault.core.category

/** What the text and the name of an image say about its category. [isLearned]: the user has filed others like it there. */
data class Judgement(val category: FusedCategory, val tags: List<AutoTag> = emptyList(), val isLearned: Boolean = false)

/** Decides on a category from the text and the name of an image, and for a screen from the pictures in it. */
fun interface TextJudge {
    /** [inside] is what the pictures in a screen show, see [PictureSigns]. It is empty for a photo. */
    fun judge(fileName: String, text: String, inside: List<Pair<String, Int>>): Judgement

    companion object {
        /** By the built-in rules alone. */
        val Plain = TextJudge { fileName, text, inside ->
            val app = AppHints.of(fileName)
            // A picture may settle what the text leaves open. It never takes back what the text says by itself.
            val found = CategoryClassifier.classify(text, app, inside)
                .let { if (it.category == null && inside.isNotEmpty()) CategoryClassifier.classify(text, app) else it }
            Judgement(FusedCategory(found.category?.id, found.subcategory?.id, found.confidence), found.tags)
        }
    }
}
