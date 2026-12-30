package com.baris.screenshotvault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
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

/** White, with lines like text, and in [area] colours that run into each other as in a photo. */
fun paintedImage(context: Context, name: String, width: Int, height: Int, area: Rect): String {
    val random = java.util.Random(7)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    val pixels = IntArray(area.width() * area.height()) { at ->
        val x = at % area.width()
        val y = at / area.width()
        fun part(base: Int) = (base + random.nextInt(120) - 60).coerceIn(0, 255)
        Color.rgb(part(60 + x * 140 / area.width()), part(60 + y * 140 / area.height()), part((x + y) / 4 % 200))
    }
    bitmap.setPixels(pixels, 0, area.width(), area.left, area.top, area.width(), area.height())
    val file = File(context.cacheDir, name)
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
    return Uri.fromFile(file).toString()
}

/** Round and square icons, arrows and stars, as every screen has them. No model has letters for these. */
fun iconImage(context: Context, name: String, lines: List<String>): String {
    val source = BitmapFactory.decodeFile(Uri.parse(textImage(context, "plain-$name", lines, height = 1_400)).path)
    val bitmap = source.copy(Bitmap.Config.ARGB_8888, true)
    source.recycle()
    val canvas = Canvas(bitmap)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(90, 60, 200) }
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 8f }
    val emoji = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 90f }
    repeat(5) { at ->
        val x = 130f + at * 200f
        canvas.drawCircle(x, 760f, 56f, fill)
        canvas.drawLine(x - 24f, 760f, x + 24f, 760f, line)
        if (at % 2 == 0) canvas.drawLine(x, 736f, x, 784f, line) else canvas.drawCircle(x, 760f, 26f, line)
        canvas.drawRoundRect(x - 56f, 900f, x + 56f, 1_012f, 24f, 24f, fill)
        canvas.drawLine(x - 26f, 940f + at * 6f, x + 26f, 972f - at * 6f, line)
        canvas.drawText(listOf("\u2B50", "\uD83D\uDCE6", "\uD83D\uDD14", "\u2764\uFE0F", "\uD83C\uDFE0")[at], x - 50f, 1_200f, emoji)
    }
    val file = File(context.cacheDir, name)
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
    return Uri.fromFile(file).toString()
}
