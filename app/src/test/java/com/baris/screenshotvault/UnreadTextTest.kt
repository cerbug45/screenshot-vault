package com.baris.screenshotvault

import com.baris.screenshotvault.core.vision.Area
import com.baris.screenshotvault.core.vision.UnreadText
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The letters drawn here are Latin, as those of other scripts may be missing on the machine; the search does not know the difference. */
class UnreadTextTest {
    private val width = UnreadText.WIDTH
    private val height = 780

    private fun find(read: List<Area> = emptyList(), ground: Color = Color.WHITE, draw: Graphics2D.() -> Unit): List<Area> {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().apply {
            color = ground
            fillRect(0, 0, width, height)
            color = Color.BLACK
            font = Font(Font.SANS_SERIF, Font.PLAIN, 16)
            setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            draw()
            dispose()
        }
        val gray = IntArray(width * height) { at ->
            val pixel = image.getRGB(at % width, at / width)
            ((pixel shr 16 and 255) * 299 + (pixel shr 8 and 255) * 587 + (pixel and 255) * 114) / 1000
        }
        return UnreadText.find(gray, width, height, read)
    }

    @Test
    fun aLineNobodyReadIsNoticed() {
        val first = Area(20, 86, 200, 104)
        assertEquals(2, find { drawString("Meeting tomorrow", 20, 100); drawString("words of another script", 20, 160) }.size)
        val found = find(listOf(first)) { drawString("Meeting tomorrow", 20, 100); drawString("words of another script", 20, 160) }
        assertEquals(1, found.size)
        assertTrue("${found.single()}", found.single().top in 140..155 && found.single().bottom in 158..172)
        assertTrue(find(listOf(first)) { drawString("Meeting tomorrow", 20, 100) }.isEmpty())
    }

    @Test
    fun soIsAParagraphAndLightTextOnDark() {
        assertTrue(find { repeat(8) { drawString("several lines right below each other", 20, 100 + it * 20) } }.size >= 6)
        assertEquals(1, find(ground = Color(20, 20, 24)) { color = Color(230, 230, 230); drawString("words in dark mode", 20, 100) }.size)
        assertEquals("a short word", 1, find { drawString("Tamam", 20, 100) }.size)
    }

    @Test
    fun theFurnitureOfAScreenIsNoText() {
        val found = find {
            // Lines between rows, a button without a label, round pictures and the icons of a bar at the bottom.
            repeat(6) { drawLine(0, 100 + it * 80, width, 100 + it * 80) }
            color = Color(100, 60, 240)
            fillRoundRect(20, 700, 320, 48, 24, 24)
            repeat(5) { fillOval(20, 112 + it * 80, 40, 40) }
            color = Color.DARK_GRAY
            repeat(4) { drawRect(40 + it * 85, 600, 14, 14); drawLine(40 + it * 85, 600, 54 + it * 85, 614) }
        }
        assertTrue("$found", found.isEmpty())
    }

    @Test
    fun aPhotoIsNoText() {
        val random = Random(4)
        val sky = find {
            paint = GradientPaint(0f, 0f, Color(90, 140, 220), 0f, 780f, Color(240, 220, 180))
            fillRect(0, 0, width, height)
            color = Color(40, 60, 50)
            for (x in 0 until width) { val top = 500 + (sin(x / 25.0) * 40).toInt(); drawLine(x, top, x, height) }
        }
        assertTrue("$sky", sky.isEmpty())
        // Leaves, gravel, fabric: strokes everywhere and no quiet row.
        val leaves = find { repeat(9_000) { color = Color(random.nextInt(256), random.nextInt(256), random.nextInt(256)); fillOval(random.nextInt(width), random.nextInt(height), 7, 7) } }
        assertTrue("$leaves", leaves.isEmpty())
    }

    @Test
    fun nothingIsThereInAnEmptyPicture() = assertFalse(UnreadText.isThere(IntArray(width * 90) { 255 }, width, 90, emptyList()))
}
