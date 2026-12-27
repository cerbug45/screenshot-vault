package com.baris.screenshotvault.feature.onboarding

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.baris.screenshotvault.R

// The introduction's pictures. They are drawn with the theme's own colours, so they suit light and dark alike and
// add nothing to the size of the app.

@Composable
internal fun AddPicture() = Stage {
    Shot(Modifier.offset((-62).dp, 6.dp).rotate(-10f))
    Shot(Modifier.offset(62.dp, 6.dp).rotate(10f))
    Shot(Modifier.offset(y = (-6).dp), raised = true)
    Badge(R.drawable.ic_add, Modifier.align(Alignment.BottomCenter).offset(y = (-18).dp))
}

@Composable
internal fun FindPicture() = Stage {
    Shot(Modifier.offset(y = (-22).dp), width = 144.dp, height = 188.dp, highlight = true, raised = true)
    Sticker(R.drawable.ic_category_receipts, Modifier.offset((-104).dp, (-54).dp))
    Sticker(R.drawable.ic_category_travel, Modifier.offset(104.dp, (-78).dp))
    Sticker(R.drawable.ic_category_food, Modifier.offset(106.dp, 4.dp))
    // A search that has found the marked line.
    Surface(
        Modifier.align(Alignment.BottomCenter).offset(y = (-20).dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    ) {
        Row(
            Modifier.size(208.dp, 52.dp).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(R.drawable.ic_search), contentDescription = null, Modifier.size(22.dp))
            Line(84.dp, MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f))
        }
    }
}

/** What comes out of the images: a trip, a sum of money, a day to remember. */
@Composable
internal fun OrderPicture() = Stage {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Finding(R.drawable.ic_trip, 74.dp, 46.dp, Modifier.offset(x = (-14).dp))
        Finding(R.drawable.ic_finance, 58.dp, 70.dp, Modifier.offset(x = 14.dp))
        Finding(R.drawable.ic_bell, 80.dp, 38.dp, Modifier.offset(x = (-14).dp))
    }
}

@Composable
private fun Finding(@DrawableRes icon: Int, title: Dp, text: Dp, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.size(216.dp, 64.dp),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceBright,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 4.dp,
    ) {
        Row(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).background(colors.primary, CircleShape), Alignment.Center) {
                Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp), tint = colors.onPrimary)
            }
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Line(title, colors.onSurface.copy(alpha = 0.32f))
                Line(text, colors.onSurface.copy(alpha = 0.14f))
            }
        }
    }
}

@Composable
internal fun PrivatePicture() = Stage {
    Surface(
        Modifier.size(152.dp, 224.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceBright,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 6.dp,
    ) {
        Column(
            Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Line(36.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
            repeat(3) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(2) { Block(Modifier.weight(1f).height(52.dp)) }
                }
            }
        }
    }
    Badge(R.drawable.ic_lock, size = 76.dp)
}

internal val PICTURE_HEIGHT = 260.dp

/** The round ground every picture stands on. */
@Composable
private fun Stage(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.size(280.dp, PICTURE_HEIGHT), contentAlignment = Alignment.Center) {
        Box(Modifier.size(248.dp).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), CircleShape))
        content()
    }
}

/** A screenshot reduced to its shapes: a title, a picture and lines of text. */
@Composable
private fun Shot(
    modifier: Modifier = Modifier,
    width: Dp = 112.dp,
    height: Dp = 160.dp,
    raised: Boolean = false,
    highlight: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.size(width, height),
        shape = RoundedCornerShape(18.dp),
        color = if (raised) colors.surfaceBright else colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = if (raised) 6.dp else 1.dp,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Line(48.dp, colors.onSurface.copy(alpha = 0.32f))
            Block(Modifier.fillMaxWidth().weight(1f))
            Line(width * 0.7f, colors.onSurface.copy(alpha = 0.14f))
            if (highlight) {
                Box(
                    Modifier.offset(x = (-5).dp).background(colors.primary.copy(alpha = 0.18f), RoundedCornerShape(6.dp))
                        .padding(5.dp),
                ) { Line(width * 0.6f, colors.primary) }
            }
            Line(width * 0.45f, colors.onSurface.copy(alpha = 0.14f))
            Spacer(Modifier.height(1.dp))
        }
    }
}

@Composable
private fun Block(modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f), RoundedCornerShape(10.dp)))
}

@Composable
private fun Line(width: Dp, color: Color) {
    Box(Modifier.size(width, 7.dp).background(color, CircleShape))
}

@Composable
private fun Badge(@DrawableRes icon: Int, modifier: Modifier = Modifier, size: Dp = 60.dp) {
    Surface(
        modifier.size(size),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        border = BorderStroke(4.dp, MaterialTheme.colorScheme.surface),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, Modifier.size(size * 0.46f)) }
    }
}

@Composable
private fun Sticker(@DrawableRes icon: Int, modifier: Modifier) {
    Surface(
        modifier.size(44.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.primary,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 2.dp,
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, Modifier.size(20.dp)) }
    }
}
