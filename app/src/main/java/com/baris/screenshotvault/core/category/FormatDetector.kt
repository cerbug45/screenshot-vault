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

    /** Widths of phone screens in pixels, upright. */
    private val screenWidths = setOf(720, 828, 1080, 1125, 1170, 1179, 1200, 1206, 1220, 1224, 1240, 1242, 1260, 1264, 1284, 1290, 1320, 1344, 1440)

    /**
     * No camera and no chat app makes pictures this narrow, and phones save their screenshots as PNG or in exactly the size
     * of the screen. Only asked once the file has turned out not to come from a camera.
     */
    private fun hasShapeOfScreen(mimeType: String, width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        val ratio = height.toFloat() / width
        return when (mimeType) {
            "image/png" -> width >= 480 && ratio >= 1.7f
            "image/jpeg", "image/webp" -> width in screenWidths && ratio >= 1.95f
            else -> false
        }
    }

    fun isScreenshotName(displayName: String): Boolean = SearchText.tokenize(displayName).joinToString("").let { name -> screenshotNames.any { it in name } }

    /**
     * [looksLikeScreen] is what the visual model says. It counts for images whose name says nothing: the system's photo
     * picker passes on a number instead of the real name.
     */
    fun detect(
        displayName: String,
        mimeType: String,
        hasCameraExif: Boolean,
        looksLikeScreen: Boolean = false,
        width: Int = 0,
        height: Int = 0,
    ): ContentFormat {
        val tokens = SearchText.tokenize(displayName)
        val joined = tokens.joinToString("")
        return when {
            screenshotNames.any { it in joined } -> ContentFormat.SCREENSHOT
            tokens.firstOrNull() in scanNames -> ContentFormat.SCAN
            hasCameraExif -> ContentFormat.CAMERA_PHOTO
            looksLikeScreen || hasShapeOfScreen(mimeType, width, height) -> ContentFormat.SCREENSHOT
            mimeType == "image/gif" -> ContentFormat.GRAPHIC
            else -> ContentFormat.UNKNOWN
        }
    }
}
