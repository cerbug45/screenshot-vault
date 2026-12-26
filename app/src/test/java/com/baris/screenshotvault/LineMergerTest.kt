package com.baris.screenshotvault

import com.baris.screenshotvault.data.ocr.LineMerger
import com.baris.screenshotvault.data.ocr.OcrLine
import com.baris.screenshotvault.data.ocr.OcrScript
import org.junit.Assert.assertEquals
import org.junit.Test

class LineMergerTest {
    private fun line(text: String, row: Int, script: OcrScript, confidence: Float = 0.9f) =
        OcrLine(text, 0, row * 100, 500, row * 100 + 60, confidence, script)

    private fun merge(vararg lines: OcrLine) = LineMerger.merge(lines.groupBy { it.script }).map { it.text }

    @Test
    fun latinLinesReadByEveryModelAppearOnce() = assertEquals(
        listOf("Hello", "World"),
        merge(
            line("Hello", 0, OcrScript.LATIN), line("World", 1, OcrScript.LATIN),
            line("Hello", 0, OcrScript.CHINESE), line("World", 1, OcrScript.KOREAN),
        ),
    )

    @Test
    fun ownScriptLineReplacesTheLatinGuessInPlace() = assertEquals(
        listOf("Title", "서울 날씨", "End"),
        merge(
            line("Title", 0, OcrScript.LATIN), line("A g LM", 1, OcrScript.LATIN, 0.4f), line("End", 2, OcrScript.LATIN),
            line("서울 날씨", 1, OcrScript.KOREAN),
        ),
    )

    @Test
    fun lineTheLatinModelMissedIsAdded() = assertEquals(
        listOf("Hello", "हिन्दी"),
        merge(line("Hello", 0, OcrScript.LATIN), line("हिन्दी", 1, OcrScript.DEVANAGARI)),
    )

    @Test
    fun japaneseWithKanaWinsOverChineseReadingTheSameLine() = assertEquals(
        listOf("東京の天気"),
        merge(line("東京天気", 0, OcrScript.CHINESE, 0.95f), line("東京の天気", 0, OcrScript.JAPANESE, 0.8f)),
    )

    @Test
    fun aStrayForeignCharacterDoesNotReplaceGoodLatinText() = assertEquals(
        listOf("Invoice number 12345"),
        merge(line("Invoice number 12345", 0, OcrScript.LATIN), line("Invoice numbe口 12345", 0, OcrScript.CHINESE)),
    )
}
