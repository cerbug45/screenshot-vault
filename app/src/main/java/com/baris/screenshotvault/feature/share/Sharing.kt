package com.baris.screenshotvault.feature.share

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.premium.PremiumFeature
import com.baris.screenshotvault.core.share.Messengers
import com.baris.screenshotvault.core.share.Outbox
import com.baris.screenshotvault.core.share.SendTarget
import com.baris.screenshotvault.data.export.Exporter
import com.baris.screenshotvault.data.export.ReportTable
import com.baris.screenshotvault.feature.premium.PremiumMark
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.time.LocalDate
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What is being made for another app. */
sealed interface Parcel {
    data object Busy : Parcel
    data object Failed : Parcel
    /** [target] is the app the user has already chosen. */
    class Ready(val files: List<File>, val mimeType: String, val target: String? = null) : Parcel
}

@HiltViewModel
class ShareViewModel @Inject constructor(private val exporter: Exporter) : ViewModel() {
    private val mutableParcel = MutableStateFlow<Parcel?>(null)
    val parcel = mutableParcel.asStateFlow()
    private var job: Job? = null

    fun images(ids: Collection<Long>, mimeType: String = "image/*", target: String? = null) = make(mimeType, target) { exporter.copies(ids) }

    fun pdf(ids: Collection<Long>) = make("application/pdf") { listOf(exporter.pdf(ids, "Screenshot Vault ${LocalDate.now()}")) }

    fun report(table: ReportTable, ids: Collection<Long>, name: String) = make("application/pdf") { listOf(exporter.report(table, ids, name)) }

    fun table(content: String, name: String) = make("text/csv") { listOf(exporter.text(content, "$name.csv")) }

    fun cancel() {
        job?.cancel()
        mutableParcel.value = null
    }

    private fun make(mimeType: String, target: String? = null, build: suspend () -> List<File>) {
        if (mutableParcel.value == Parcel.Busy) return
        mutableParcel.value = Parcel.Busy
        job = viewModelScope.launch {
            mutableParcel.value = try {
                build().let { if (it.isEmpty()) Parcel.Failed else Parcel.Ready(it, mimeType, target) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Parcel.Failed
            } catch (_: OutOfMemoryError) {
                Parcel.Failed
            }
        }
    }
}

/** Shows that something is being prepared and hands it to the system's share sheet. Goes with a [ShareViewModel] in the same screen. */
@Composable
fun ShareStatus(viewModel: ShareViewModel) {
    val parcel by viewModel.parcel.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(parcel) {
        when (val current = parcel) {
            null, Parcel.Busy -> return@LaunchedEffect
            Parcel.Failed -> context.say(R.string.share_failed)
            is Parcel.Ready -> if (!Outbox.share(context, current.files, current.mimeType, current.target)) context.say(R.string.share_failed)
        }
        viewModel.cancel()
    }
    if (parcel == Parcel.Busy) {
        AlertDialog(
            onDismissRequest = viewModel::cancel,
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                    Text(stringResource(R.string.share_preparing))
                }
            },
            confirmButton = { TextButton(viewModel::cancel) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun Context.say(text: Int) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

/**
 * Where to send one image or several: the messengers on this device first, then everything else. [onSafe] is only given for
 * a single image.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendSheet(count: Int, onDismiss: () -> Unit, onSend: (String?) -> Unit, onSafe: (() -> Unit)?, onPdf: () -> Unit) {
    val context = LocalContext.current
    val targets = remember { Messengers.installed(context) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 28.dp), Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.send_title), style = MaterialTheme.typography.titleLarge)
            Text(pluralStringResource(R.plurals.images_count, count, count), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (targets.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    targets.forEach { target -> Target(target) { onDismiss(); onSend(target.packageName) } }
                }
            }
            Group {
                Way(R.string.send_other, R.string.send_other_text, R.drawable.ic_share, null) { onDismiss(); onSend(null) }
                if (onSafe != null) Way(R.string.share_safe, R.string.share_safe_text, R.drawable.ic_shield, PremiumFeature.SAFE_SHARE) { onDismiss(); onSafe() }
                Way(R.string.share_pdf, R.string.share_pdf_text, R.drawable.ic_receipt, PremiumFeature.PDF) { onDismiss(); onPdf() }
            }
        }
    }
}

/** An app with its own icon and name, as the user knows it. */
@Composable
private fun Target(target: SendTarget, onClick: () -> Unit) {
    Column(
        Modifier.width(76.dp).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 2.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
    ) {
        AppIcon(target, Modifier.size(52.dp))
        Text(target.name, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun AppIcon(target: SendTarget, modifier: Modifier = Modifier) {
    val picture = remember(target) { target.icon.toBitmap(144, 144).asImageBitmap() }
    Image(picture, null, modifier)
}

/** Sending is what most images are opened for, so it stands out: the user's messenger at one touch, and all other ways next to it. */
@Composable
fun SendButtons(onSend: (String?) -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val first = remember { Messengers.installed(context).firstOrNull() }
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        if (first != null) {
            Button({ onSend(first.packageName) }, Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                AppIcon(first, Modifier.size(26.dp))
                Text(stringResource(R.string.send_with, first.name), Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FilledTonalButton(onMore, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                Icon(painterResource(R.drawable.ic_send), null, Modifier.size(20.dp))
                Text(stringResource(R.string.send_more), Modifier.padding(start = 6.dp), maxLines = 1)
            }
        } else {
            Button(onMore, Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(painterResource(R.drawable.ic_send), null, Modifier.size(20.dp))
                Text(stringResource(R.string.send_title), Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun Way(title: Int, text: Int, icon: Int, feature: PremiumFeature?, onClick: () -> Unit) {
    GroupRow(stringResource(title), Modifier.clickable(onClick = onClick), icon, stringResource(text)) {
        if (feature != null) PremiumMark(feature)
    }
}
