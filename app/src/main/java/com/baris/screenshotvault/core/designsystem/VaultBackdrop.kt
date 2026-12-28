package com.baris.screenshotvault.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * Lightweight, resolution-independent recreation of the approved lavender wallpaper.
 * Drawn natively so it adds no large bitmap to the APK and scales cleanly on every screen.
 */
@Composable
fun VaultBackdrop(dark: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (dark) {
            drawRect(Brush.linearGradient(listOf(Color(0xFF05040C), Color(0xFF120B2A), Color(0xFF04040A))))
            glow(Color(0xFF7C4DFF), 0.34f, w * 0.05f, h * 0.04f, w * 0.95f)
            glow(Color(0xFF4F46E5), 0.20f, w * 1.05f, h * 0.42f, w * 0.80f)
            glow(Color(0xFFB04DFF), 0.22f, w * 0.10f, h * 0.92f, w * 0.85f)
            glow(Color(0xFF22D3EE), 0.10f, w * 0.95f, h * 0.08f, w * 0.60f)
            glow(Color(0xFF8B5CF6), 0.18f, w * 0.50f, h * 0.68f, w * 0.70f)
            drawDarkRibbons(w, h)
        } else {
            drawRect(Brush.linearGradient(
                colors = listOf(Color(0xFFF6F4FF), Color(0xFFECE8FC), Color(0xFFF7F5FF)),
                start = androidx.compose.ui.geometry.Offset(0f, 0f),
                end = androidx.compose.ui.geometry.Offset(w, h)
            ))
            // Top-left violet bloom and its fine luminous contour.
            val top = Path().apply {
                moveTo(0f, 0f); lineTo(w * 0.53f, 0f)
                cubicTo(w * 0.37f, h * 0.09f, w * 0.25f, h * 0.15f, 0f, h * 0.18f)
                close()
            }
            drawPath(top, Brush.linearGradient(listOf(Color(0xFFCBB7FB), Color(0xFFDDD1FC), Color(0x00DDD1FC))))
            val topLine = Path().apply {
                moveTo(w * 0.43f, 0f)
                cubicTo(w * 0.34f, h * 0.08f, w * 0.22f, h * 0.14f, 0f, h * 0.18f)
            }
            drawPath(topLine, Color.White.copy(alpha = 0.72f), style = Stroke(width = 1.2f))
            drawCircle(Color(0xFF9D7AF0).copy(alpha = 0.18f), w * 0.047f, center = androidx.compose.ui.geometry.Offset(w * 0.07f, h * 0.25f))
            drawCircle(Color(0xFF9D7AF0).copy(alpha = 0.10f), w * 0.16f, center = androidx.compose.ui.geometry.Offset(w * 1.02f, h * 0.57f))
            glow(Color.White, 0.85f, w * 0.85f, h * 0.20f, w * 0.70f)
            glow(Color(0xFF9B70F5), 0.16f, w * 1.0f, h * 0.55f, w * 0.75f)
            // Broad translucent lower-left sweep.
            val lowerLeft = Path().apply {
                moveTo(0f, h * 0.72f)
                cubicTo(w * 0.24f, h * 0.74f, w * 0.43f, h * 0.84f, w * 0.53f, h)
                lineTo(0f, h); close()
            }
            drawPath(lowerLeft, Brush.linearGradient(listOf(Color(0xFFD9D0FB).copy(alpha = 0.62f), Color(0x00D9D0FB))))
            // Layered flowing ribbons at the bottom-right.
            val pale = Path().apply {
                moveTo(w * 0.08f, h); cubicTo(w * 0.40f, h * 0.88f, w * 0.70f, h * 0.90f, w, h * 0.72f)
                lineTo(w, h * 0.82f); cubicTo(w * 0.70f, h * 0.98f, w * 0.36f, h * 0.96f, w * 0.08f, h); close()
            }
            drawPath(pale, Brush.linearGradient(listOf(Color(0x00FFFFFF), Color(0xFFC8B5FA).copy(alpha = 0.72f), Color(0xFFE6DEFF))))
            val violet = Path().apply {
                moveTo(w * 0.18f, h); cubicTo(w * 0.52f, h * 0.91f, w * 0.76f, h * 0.91f, w, h * 0.78f)
                lineTo(w, h * 0.89f); cubicTo(w * 0.72f, h * 0.99f, w * 0.43f, h * 0.99f, w * 0.18f, h); close()
            }
            drawPath(violet, Brush.linearGradient(listOf(Color(0xFFB99AF8).copy(alpha = 0.28f), Color(0xFF8D59F0).copy(alpha = 0.45f), Color(0xFFB99AF8).copy(alpha = 0.48f))))
            val contour = Path().apply {
                moveTo(w * 0.43f, h); cubicTo(w * 0.67f, h * 0.92f, w * 0.82f, h * 0.88f, w, h * 0.83f)
            }
            drawPath(contour, Color.White.copy(alpha = 0.78f), style = Stroke(width = 1.3f))
            val upperContour = Path().apply {
                moveTo(w * 0.68f, h); cubicTo(w * 0.80f, h * 0.92f, w * 0.88f, h * 0.78f, w, h * 0.75f)
            }
            drawPath(upperContour, Color.White.copy(alpha = 0.56f), style = Stroke(width = 1f))
        }
    }
}

private fun DrawScope.drawDarkRibbons(w: Float, h: Float) {
    val ribbon = Path().apply {
        moveTo(w * 0.12f, h); cubicTo(w * 0.48f, h * 0.88f, w * 0.72f, h * 0.92f, w, h * 0.76f)
        lineTo(w, h * 0.91f); cubicTo(w * 0.68f, h, w * 0.42f, h * 0.97f, w * 0.12f, h); close()
    }
    drawPath(ribbon, Brush.linearGradient(listOf(Color(0xFF39245F).copy(alpha = 0.22f), Color(0xFF7445C9).copy(alpha = 0.42f), Color(0xFF39245F).copy(alpha = 0.18f))))
    val edge = Path().apply {
        moveTo(w * 0.12f, h); cubicTo(w * 0.48f, h * 0.88f, w * 0.72f, h * 0.92f, w, h * 0.76f)
    }
    drawPath(edge, Color(0xFFC4ADFF).copy(alpha = 0.45f), style = Stroke(width = 1.4f))
}

private fun DrawScope.glow(color: Color, alpha: Float, x: Float, y: Float, radius: Float) {
    val center = androidx.compose.ui.geometry.Offset(x, y)
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center, radius), radius, center)
}
