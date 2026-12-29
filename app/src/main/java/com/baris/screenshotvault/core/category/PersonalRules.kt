package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.core.text.StatusBar

/** One image the user has filed. */
data class FiledImage(val fileName: String, val head: String, val categoryId: Long, val subcategoryId: Long?)

/**
 * What the user's own corrections say about images of the same origin: the same app, website or heading. A rule takes
 * [EXAMPLES] images that agree and none that does not, so a single exception is never made a habit. Everything is worked
 * out from the filed images themselves; nothing is stored, and nothing leaves the device.
 */
class PersonalRules private constructor(private val choices: Map<String, Choice>) {
    data class Choice(val categoryId: Long, val subcategoryId: Long?)

    val isEmpty: Boolean get() = choices.isEmpty()

    fun choiceFor(fileName: String, head: String): Choice? =
        if (isEmpty) null else keys(fileName, head).firstNotNullOfOrNull { choices[it] }

    override fun equals(other: Any?) = other is PersonalRules && other.choices == choices
    override fun hashCode() = choices.hashCode()

    companion object {
        val None = PersonalRules(emptyMap())

        /** How much of a text is needed for [keys]. */
        const val HEAD_CHARS = 600

        private const val EXAMPLES = 2

        /** Everything in one app is a big claim, so it takes more. */
        private const val EXAMPLES_OF_APP = 3
        private const val LONGEST_HEADING = 40
        private const val APP = "app "

        private val site = Regex("""(?i)(?<![@\w.-])(?:https?://)?(?:www\.)?((?:[a-z0-9-]{2,30}\.){1,3}(?:com|net|org|io|app|shop|store|de|fr|es|br|id|tr|pt|co))(?![\w@-])""")

        fun learn(images: List<FiledImage>): PersonalRules {
            val byKey = HashMap<String, MutableList<FiledImage>>()
            images.forEach { image -> keys(image.fileName, image.head).forEach { byKey.getOrPut(it) { mutableListOf() } += image } }
            val choices = byKey.mapNotNull { (key, filed) ->
                if (filed.size < (if (key.startsWith(APP)) EXAMPLES_OF_APP else EXAMPLES)) return@mapNotNull null
                val category = filed.map { it.categoryId }.distinct().singleOrNull() ?: return@mapNotNull null
                // They may agree on the category only.
                key to Choice(category, filed.map { it.subcategoryId }.distinct().singleOrNull())
            }
            return if (choices.isEmpty()) None else PersonalRules(choices.toMap())
        }

        /** What an image can be recognised by, the most telling first. */
        internal fun keys(fileName: String, head: String): List<String> {
            val lines = StatusBar.removed(head.take(HEAD_CHARS).lines().map { it.trim() }.filter { it.isNotEmpty() })
            val heading = lines.firstOrNull { line -> line.count(Char::isLetter) >= 3 }
                ?.takeIf { line -> line.length <= LONGEST_HEADING && line.none(Char::isDigit) }
                ?.let { SearchText.tokenize(it).joinToString(" ") }
            val page = lines.firstNotNullOfOrNull { site.find(it)?.groupValues?.get(1)?.lowercase() }
            return listOfNotNull(heading?.let { "head $it" }, page?.let { "site $it" }, AppHints.nameOf(fileName)?.let { APP + it })
        }
    }
}
