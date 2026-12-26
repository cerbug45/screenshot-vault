package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.domain.model.ContentFormat

/** How an image was made, from evidence only; without it the format is [ContentFormat.UNKNOWN]. */
object FormatDetector {
    private val screenshotNames =
        listOf("screenshot", "ekrangoruntusu", "bildschirmfoto", "capturadepantalla", "capturedecran")
    private val scanNames = setOf("scan", "tarama", "camscanner", "adobescan")

    fun detect(displayName: String, mimeType: String, hasCameraExif: Boolean): ContentFormat {
        val tokens = SearchText.tokenize(displayName)
        val joined = tokens.joinToString("")
        return when {
            screenshotNames.any { it in joined } -> ContentFormat.SCREENSHOT
            tokens.firstOrNull() in scanNames -> ContentFormat.SCAN
            hasCameraExif -> ContentFormat.CAMERA_PHOTO
            mimeType == "image/gif" -> ContentFormat.GRAPHIC
            else -> ContentFormat.UNKNOWN
        }
    }
}
