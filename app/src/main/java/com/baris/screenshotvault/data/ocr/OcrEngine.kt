package com.baris.screenshotvault.data.ocr

/** Reads the text in a stored image. */
interface OcrEngine {
    /** Empty if the image has no readable text. Throws if the image cannot be opened or read. */
    suspend fun recognize(uri: String): String
}
