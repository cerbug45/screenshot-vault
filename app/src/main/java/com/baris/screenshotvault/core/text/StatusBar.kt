package com.baris.screenshotvault.core.text

/** The line with the clock, the network and the battery that a screenshot begins with. It says nothing about the picture. */
internal object StatusBar {
    private val pattern = Regex("""^\W*(?:[01]?\d|2[0-3])[:.][0-5]\d(?:\s?[AaPp][Mm])?\W*(?:.{0,24}?\d{1,3}\s?%?)?\W*$""")

    /** [lines] without it. The clock alone is only taken off if something follows. */
    fun removed(lines: List<String>): List<String> = if (lines.size > 1 && pattern.matches(lines[0])) lines.drop(1) else lines
}
