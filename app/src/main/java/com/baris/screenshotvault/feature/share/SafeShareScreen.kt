package com.baris.screenshotvault.feature.share

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.designsystem.ChoiceChip
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.insight.Redactor
import com.baris.screenshotvault.core.insight.SensitiveKind
import com.baris.screenshotvault.core.insight.WordBox
import com.baris.screenshotvault.core.security.SecureScreen
import com.baris.screenshotvault.core.share.Outbox
import com.baris.screenshotvault.data.export.Exporter
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.ocr.OcrEngine
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.feature.vault.label
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

@HiltViewModel
class SafeShareViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val dao: ScreenshotDao,
    private val store: ImageStore,
    private val engine: OcrEngine,
    private val exporter: Exporter,
) : ViewModel() {
    private val id: Long = checkNotNull(saved["id"])
    private var name = ""
    private var isPhoto = false
    private var lines: List<List<WordBox>> = emptyList()

    var picture by mutableStateOf<Bitmap?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    var reading by mutableStateOf(true)
        private set
    var busy by mutableStateOf(false)
        private set

    /** The words that were found by themselves, by kind. */
    var found by mutableStateOf<Map<SensitiveKind, Set<Int>>>(emptyMap())
        private set
    private var hidden by mutableStateOf<Set<Int>>(emptySet())
    private val drawn = mutableStateListOf<WordBox>()

    val areas: List<WordBox> get() = Redactor.masks(lines, hidden) + drawn
    val count: Int get() = areas.size

    init {
        viewModelScope.launch {
            try {
                val row = checkNotNull(dao.findById(id))
                name = row.displayName
                isPhoto = row.contentFormat == ContentFormat.CAMERA_PHOTO
                val loaded = store.picture(row.uri, PIXELS)
                picture = loaded
                lines = engine.words(loaded)
                found = Redactor.find(lines)
                hidden = found.values.flatten().toSet()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Without words the user can still cover parts by hand.
                failed = picture == null
            } catch (_: OutOfMemoryError) {
                failed = picture == null
            } finally {
                reading = false
            }
        }
    }

    fun isHidden(kind: SensitiveKind) = found[kind].orEmpty().all { it in hidden }

    fun toggle(kind: SensitiveKind) { found[kind].orEmpty().let { hidden = if (isHidden(kind)) hidden - it else hidden + it } }

    /** Uncovers what is at this point of the picture, or covers the word there. */
    fun touch(x: Float, y: Float) {
        fun WordBox.holds(room: Int = 0) = x >= left - room && x <= right + room && y >= top - room && y <= bottom + room
        val last = drawn.indexOfLast { it.holds() }
        if (last >= 0) {
            drawn.removeAt(last)
            return
        }
        val words = lines.flatten()
        val at = words.indexOfFirst { it.holds() }.takeIf { it >= 0 } ?: words.indexOfFirst { it.holds(ROOM) }
        if (at >= 0) hidden = if (at in hidden) hidden - at else hidden + at
    }

    fun cover(from: Offset, to: Offset) {
        val limit = picture ?: return
        val area = WordBox(
            "", minOf(from.x, to.x).toInt().coerceIn(0, limit.width), minOf(from.y, to.y).toInt().coerceIn(0, limit.height),
            maxOf(from.x, to.x).toInt().coerceIn(0, limit.width), maxOf(from.y, to.y).toInt().coerceIn(0, limit.height),
        )
        if (area.right - area.left > LEAST && area.bottom - area.top > LEAST) drawn += area
    }

    fun reset() {
        drawn.clear()
        hidden = found.values.flatten().toSet()
    }

    fun share(onReady: (File) -> Unit) {
        val current = picture ?: return
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                onReady(exporter.covered(current, areas, name, isPhoto))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } catch (_: OutOfMemoryError) {
                failed = true
            } finally {
                busy = false
            }
        }
    }

    private companion object {
        /** A long screenshot in full, at the usual width of a phone. */
        const val PIXELS = 8_000_000L
        const val ROOM = 16
        const val LEAST = 8
    }
}

/** Shows what would be shared, with everything sensitive already covered. A touch changes one word, a drag covers an area. */
@Composable
fun SafeShareRoute(onBack: () -> Unit, viewModel: SafeShareViewModel = hiltViewModel()) {
    SecureScreen()
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.share_safe), onBack) {
            if (viewModel.picture != null) TextButton(viewModel::reset) { Text(stringResource(R.string.share_reset)) }
        }
        val picture = viewModel.picture
        when {
            viewModel.failed -> return@Column EmptyState(R.drawable.ic_broken, stringResource(R.string.share_failed))
            picture == null -> return@Column Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        }
        Text(
            when {
                viewModel.reading -> stringResource(R.string.share_searching)
                viewModel.count == 0 -> stringResource(R.string.share_nothing_found)
                else -> pluralStringResource(R.plurals.share_covered, viewModel.count, viewModel.count)
            },
            Modifier.padding(horizontal = ScreenEdge, vertical = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (viewModel.found.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = ScreenEdge), Arrangement.spacedBy(8.dp)) {
                viewModel.found.keys.forEach { kind -> ChoiceChip(viewModel.isHidden(kind), { viewModel.toggle(kind) }, stringResource(kind.label), R.drawable.ic_shield) }
            }
        }
        Covered(picture, viewModel, Modifier.weight(1f).fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 8.dp))
        Text(stringResource(R.string.share_safe_hint), Modifier.padding(horizontal = ScreenEdge), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Button(
            { viewModel.share { Outbox.share(context, listOf(it), if (it.extension == "jpg") "image/jpeg" else "image/png") } },
            Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp).heightIn(min = 52.dp), enabled = !viewModel.busy && !viewModel.reading,
        ) { Text(stringResource(R.string.share)) }
    }
}

@Composable
private fun Covered(picture: Bitmap, viewModel: SafeShareViewModel, modifier: Modifier) {
    val image = remember(picture) { picture.asImageBitmap() }
    val areas = viewModel.areas
    val name = stringResource(R.string.share_safe)
    var from by remember { mutableStateOf<Offset?>(null) }
    var to by remember { mutableStateOf(Offset.Zero) }

    /** From a point on the screen to one in the picture, which is shown as large as fits and in the middle. */
    fun scaleFor(size: Size) = minOf(size.width / picture.width, size.height / picture.height)
    fun startFor(size: Size) = Offset((size.width - picture.width * scaleFor(size)) / 2, (size.height - picture.height * scaleFor(size)) / 2)
    Canvas(
        modifier.semantics { contentDescription = name }
            .pointerInput(picture) {
                detectTapGestures { at ->
                    val point = (at - startFor(Size(size.width.toFloat(), size.height.toFloat()))) / scaleFor(Size(size.width.toFloat(), size.height.toFloat()))
                    viewModel.touch(point.x, point.y)
                }
            }
            .pointerInput(picture) {
                val area = Size(size.width.toFloat(), size.height.toFloat())
                detectDragGestures(
                    onDragStart = { from = it; to = it },
                    onDragEnd = {
                        from?.let { viewModel.cover((it - startFor(area)) / scaleFor(area), (to - startFor(area)) / scaleFor(area)) }
                        from = null
                    },
                    onDragCancel = { from = null },
                ) { change, _ -> to = change.position }
            },
    ) {
        val scale = scaleFor(size)
        val start = startFor(size)
        drawImage(image, dstOffset = IntOffset(start.x.toInt(), start.y.toInt()), dstSize = IntSize((picture.width * scale).toInt(), (picture.height * scale).toInt()))
        clipRect(start.x, start.y, start.x + picture.width * scale, start.y + picture.height * scale) {
            areas.forEach {
                drawRect(Color.Black, start + Offset(it.left * scale, it.top * scale), Size((it.right - it.left) * scale, (it.bottom - it.top) * scale))
            }
        }
        from?.let { drawRect(Color.Black.copy(alpha = 0.6f), Offset(minOf(it.x, to.x), minOf(it.y, to.y)), Size(Math.abs(to.x - it.x), Math.abs(to.y - it.y))) }
    }
}
