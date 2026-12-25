package com.baris.screenshotvault

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import java.io.File

fun testImage(context: Context, name: String, color: Int, width: Int = 120, height: Int = 200): String {
    val file = File(context.cacheDir, name)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565).apply { eraseColor(color) }
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
    return Uri.fromFile(file).toString()
}
