package com.baris.screenshotvault.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** A name, its value in words and how long its bar is, from 0 to 1. */
data class Bar(val name: String, val value: String, val share: Float)

/** One bar below the other, each with its name and value written out. */
@Composable
fun BarList(bars: List<Bar>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        bars.forEach { bar ->
            Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp)) {
                Row {
                    Text(bar.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(bar.value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box(Modifier.fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) {
                    if (bar.share > 0) Box(Modifier.fillMaxWidth(bar.share.coerceIn(0.01f, 1f)).fillMaxHeight().background(MaterialTheme.colorScheme.primary, CircleShape))
                }
            }
        }
    }
}

/** Columns side by side, for months. [bars] are read out one by one; only the names fit under them. */
@Composable
fun ColumnChart(bars: List<Bar>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(140.dp), Arrangement.spacedBy(6.dp), Alignment.Bottom) {
        bars.forEach { bar ->
            Column(
                Modifier.weight(1f).fillMaxHeight().clearAndSetSemantics { contentDescription = "${bar.name}: ${bar.value}" },
                Arrangement.spacedBy(6.dp, Alignment.Bottom), Alignment.CenterHorizontally,
            ) {
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.BottomCenter) {
                    val color = if (bar.share > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    Box(Modifier.fillMaxWidth().fillMaxHeight(bar.share.coerceIn(0.02f, 1f)).background(color, MaterialTheme.shapes.extraSmall))
                }
                Text(bar.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

/** A line through [points], whose x and y both run from 0 to 1. [target] is drawn as a level. */
@Composable
fun LineChart(points: List<Offset>, description: String, target: Float? = null) {
    val line = MaterialTheme.colorScheme.primary
    val level = MaterialTheme.colorScheme.tertiary
    Canvas(Modifier.fillMaxWidth().height(140.dp).padding(8.dp).semantics { contentDescription = description }) {
        fun place(point: Offset) = Offset(point.x * size.width, (1 - point.y) * size.height)
        target?.let { drawLine(level, place(Offset(0f, it)), place(Offset(1f, it)), 1.5.dp.toPx()) }
        val path = Path()
        points.map(::place).forEachIndexed { index, point -> if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y) }
        drawPath(path, line, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        points.map(::place).forEach { drawCircle(line, 4.dp.toPx(), it) }
    }
}
