package com.baris.screenshotvault.data.ocr

/** Reads the text in a stored image. */
interface OcrEngine {
    /**
     * Empty if the image has no readable text. Throws if the image cannot be opened or read.
     *
     * [onRead] gets the result as soon as the last part of the image has been read. A cancellation can still arrive
     * before this function returns; the caller then has the complete text from [onRead]. May run for several images at once.
     */
    suspend fun recognize(uri: String, onRead: (String) -> Unit = {}): String

    /** The words in [picture] line by line, with where they stand. */
    suspend fun words(picture: android.graphics.Bitmap): List<List<com.baris.screenshotvault.core.insight.WordBox>> = emptyList()

    /** Images that were read before and are worth another look now, because a script has turned up that was not looked for. */
    fun takeWorthRereading(): List<String> = emptyList()

    /** Frees what [recognize] keeps between images. */
    fun release() = Unit

    /** More images are expected shortly: what is kept stays for a while and is freed if none come. */
    fun rest() = release()
}
