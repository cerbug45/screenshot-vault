package com.baris.screenshotvault.data.ocr

/** Reads the text in a stored image. */
interface OcrEngine {
    /**
     * Empty if the image has no readable text. Throws if the image cannot be opened or read.
     *
     * [onRead] gets the result as soon as the last part of the image has been read. A cancellation can still arrive
     * before this function returns; the caller then has the complete text from [onRead].
     */
    suspend fun recognize(uri: String, onRead: (String) -> Unit = {}): String

    /** Frees what [recognize] keeps between images. Not to be called while it runs. */
    fun release() = Unit
}
