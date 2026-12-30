package com.baris.screenshotvault.core.vision

/** What can be said about a picture in words. [maybe] is what the model is not sure of, and is always shown as such. */
data class Summary(val seen: List<String>, val maybe: List<String>) {
    companion object {
        private const val SURE = 70
        private const val POSSIBLE = 55
        private const val MOST = 5

        /** [language] is a language code. Labels that say nothing to a reader, such as "monochrome", are left out. */
        fun of(storedLabels: String?, language: String): Summary {
            val code = if (language == "in") "id" else language
            val labels = StoredLabels.seen(storedLabels)
            fun names(range: IntRange) = labels.filter { it.second in range }
                .mapNotNull { LabelBook.entryFor(it.first)?.name(code) }.distinct()
            val seen = names(SURE..100).take(MOST)
            return Summary(seen, (names(POSSIBLE until SURE) - seen.toSet()).take(MOST))
        }
    }
}
