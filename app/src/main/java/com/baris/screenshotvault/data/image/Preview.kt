package com.baris.screenshotvault.data.image

import android.graphics.Bitmap
import com.baris.screenshotvault.core.vision.Pixels

internal const val PREVIEW_SIDE = 72

/**
 * Halved until its shorter side is under 144 pixels. Halving averages every pixel, while one big step would skip most of
 * them and give copies of different sizes different results.
 */
internal fun Bitmap.toPreview(): Pixels {
    var small = this
    while (minOf(small.width, small.height) >= PREVIEW_SIDE * 2) {
        val next = Bitmap.createScaledBitmap(small, small.width / 2, small.height / 2, true)
        if (small !== this) small.recycle()
        small = next
    }
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    return Pixels(small.width, small.height, pixels).also { if (small !== this) small.recycle() }
}
