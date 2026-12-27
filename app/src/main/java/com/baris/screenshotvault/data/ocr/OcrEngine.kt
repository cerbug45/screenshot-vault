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

    /** How many readings of one part of an image with one model may run at once. */
    fun prepare(parallel: Int) = Unit

    /** Frees what [recognize] keeps between images. */
    fun release() = Unit

    /** More images are expected shortly: what is kept stays for a while and is freed if none come. */
    fun rest() = release()
}
