package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.domain.model.ContentFormat

/** How an image was made, from evidence only; without it the format is [ContentFormat.UNKNOWN]. */
object FormatDetector {
    private val screenshotNames = listOf(
        "screenshot", "ekrangoruntusu", "ekranresmi", "ekranalintisi", "bildschirmfoto", "capturadepantalla",
        "capturedecran", "capturadetela", "capturadeecra", "tangkapanlayar", "cuplikanlayar",
    )
    private val scanNames = setOf("scan", "tarama", "camscanner", "adobescan")

    /**
     * [looksLikeScreen] is what the visual model says. It counts for images whose name says nothing: the system's photo
     * picker passes on a number instead of the real name.
     */
    fun detect(
        displayName: String,
        mimeType: String,
        hasCameraExif: Boolean,
        looksLikeScreen: Boolean = false,
    ): ContentFormat {
        val tokens = SearchText.tokenize(displayName)
        val joined = tokens.joinToString("")
        return when {
            screenshotNames.any { it in joined } -> ContentFormat.SCREENSHOT
            tokens.firstOrNull() in scanNames -> ContentFormat.SCAN
            hasCameraExif -> ContentFormat.CAMERA_PHOTO
            looksLikeScreen -> ContentFormat.SCREENSHOT
            mimeType == "image/gif" -> ContentFormat.GRAPHIC
            else -> ContentFormat.UNKNOWN
        }
    }
}
