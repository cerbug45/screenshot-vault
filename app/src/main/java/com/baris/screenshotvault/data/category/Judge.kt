package com.baris.screenshotvault.data.category

import com.baris.screenshotvault.core.category.FusedCategory
import com.baris.screenshotvault.core.category.Judgement
import com.baris.screenshotvault.core.category.PersonalRules
import com.baris.screenshotvault.core.category.TextJudge
import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.core.database.ScreenshotDao
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/** The built-in rules, and before them what the user's own corrections have taught. */
@Singleton
class Judge @Inject constructor(private val dao: ScreenshotDao) : TextJudge {
    @Volatile
    private var rules = PersonalRules.None

    override fun judge(fileName: String, text: String, inside: List<Pair<String, Int>>): Judgement {
        val plain = TextJudge.Plain.judge(fileName, text, inside)
        val choice = rules.choiceFor(fileName, text) ?: return plain
        return Judgement(FusedCategory(choice.categoryId, choice.subcategoryId, LEARNED), plain.tags, isLearned = true)
    }

    /**
     * Follows what the user files by hand until cancelled. When that makes a new rule or ends one, the images it is about
     * are put back into the queue of the [Categorizer].
     */
    suspend fun learn() = dao.observeFiledByHand(PersonalRules.HEAD_CHARS, MOST_EXAMPLES).distinctUntilChanged().conflate().collect { filed ->
        val before = rules
        val now = PersonalRules.learn(filed.map { it.toFiledImage() })
        if (now != before) {
            rules = now
            requeue(before, now)
        }
        delay(PAUSE_MS)
    }

    private suspend fun requeue(before: PersonalRules, now: PersonalRules) {
        var last = 0L
        while (true) {
            val batch = dao.filedAutomatically(last, PersonalRules.HEAD_CHARS, CategoryClassifier.VERSION, BATCH)
            if (batch.isEmpty()) return
            last = batch.last().id
            batch.forEach { image ->
                val choice = now.choiceFor(image.displayName, image.head)
                val isDue = if (choice != null) choice.categoryId != image.categoryId || choice.subcategoryId != image.subcategoryId
                else before.choiceFor(image.displayName, image.head) != null
                if (isDue) dao.setClassifierVersion(image.id, 0)
            }
        }
    }

    private companion object {
        /** Sure, but not as sure as the user is about the very image. */
        const val LEARNED = 0.95f
        const val MOST_EXAMPLES = 1_000
        const val BATCH = 200
        const val PAUSE_MS = 2_000L
    }
}
