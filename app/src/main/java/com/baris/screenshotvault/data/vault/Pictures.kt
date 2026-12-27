package com.baris.screenshotvault.data.vault

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** Decodes an image that only exists in memory, about [side] pixels wide. Null if it is damaged. */
internal fun decodePicture(bytes: ByteArray, side: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= side) sample *= 2
    // A very long screenshot would otherwise not fit into memory.
    while ((bounds.outWidth / sample).toLong() * (bounds.outHeight / sample) > 12_000_000) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}
