package com.baris.screenshotvault.feature.detail

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.baris.screenshotvault.R
import com.baris.screenshotvault.domain.model.Screenshot

private const val MAX_ZOOM = 8f
private const val TAP_ZOOM = 3f

/** Enough pixels for small print to stay sharp when zoomed in, without loading a huge image as it is. */
private const val DECODE_EDGE = 4096

private fun Offset.within(size: IntSize, zoom: Float): Offset {
    val x = size.width * (zoom - 1) / 2
    val y = size.height * (zoom - 1) / 2
    return Offset(this.x.coerceIn(-x, x), this.y.coerceIn(-y, y))
}

/** The image over the whole screen: two fingers zoom and move it, a double tap switches between near and whole. */
@Composable
internal fun ZoomViewer(item: Screenshot, onClose: () -> Unit) {
    var zoom by remember { mutableStateOf(1f) }
    var move by remember { mutableStateOf(Offset.Zero) }
    val context = LocalContext.current
    BackHandler(onBack = onClose)
    Box(
        Modifier.fillMaxSize().background(Color.Black).clipToBounds()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { tap ->
                    if (zoom > 1f) {
                        zoom = 1f
                        move = Offset.Zero
                    } else {
                        zoom = TAP_ZOOM
                        val from = tap - Offset(size.width / 2f, size.height / 2f)
                        move = (from * (1 - TAP_ZOOM)).within(size, TAP_ZOOM)
                    }
                })
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, change, _ ->
                    val next = (zoom * change).coerceIn(1f, MAX_ZOOM)
                    val from = centroid - Offset(size.width / 2f, size.height / 2f)
                    // What is between the fingers stays between them.
                    move = (from - (from - move) * (next / zoom) + pan).within(size, next)
                    zoom = next
                }
            },
    ) {
        AsyncImage(
            model = remember(item.uri) { ImageRequest.Builder(context).data(item.uri).size(DECODE_EDGE).build() },
            contentDescription = item.displayName,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = move.x
                translationY = move.y
            },
        )
        IconButton(onClose, Modifier.align(Alignment.TopEnd).padding(8.dp).background(Color.Black.copy(alpha = 0.5f))) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.zoom_close), tint = Color.White)
        }
    }
}
