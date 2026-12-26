package com.baris.screenshotvault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File

fun testImage(context: Context, name: String, color: Int, width: Int = 120, height: Int = 200): String {
    val file = File(context.cacheDir, name)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565).apply { eraseColor(color) }
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
    return Uri.fromFile(file).toString()
}

/** Black text on white, drawn with the system fonts, one string per line. */
fun textImage(
    context: Context,
    name: String,
    lines: List<String>,
    width: Int = 1080,
    height: Int = 200 + lines.size * 130,
    rotate: Int = 0,
    top: Float = 150f,
): String {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.WHITE)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 64f
    }
    lines.forEachIndexed { index, line -> canvas.drawText(line, 60f, top + index * 130f, paint) }
    val file = File(context.cacheDir, name)
    if (rotate == 0) {
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    } else {
        // Stored turned, with an EXIF tag saying how to turn it back, as cameras do.
        val matrix = Matrix().apply { postRotate(-rotate.toFloat()) }
        val turned = Bitmap.createBitmap(bitmap, 0, 0, width, height, matrix, true)
        file.outputStream().use { turned.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        turned.recycle()
        ExifInterface(file).apply {
            setAttribute(
                ExifInterface.TAG_ORIENTATION,
                when (rotate) {
                    90 -> ExifInterface.ORIENTATION_ROTATE_90
                    180 -> ExifInterface.ORIENTATION_ROTATE_180
                    else -> ExifInterface.ORIENTATION_ROTATE_270
                }.toString(),
            )
            saveAttributes()
        }
    }
    bitmap.recycle()
    return Uri.fromFile(file).toString()
}
