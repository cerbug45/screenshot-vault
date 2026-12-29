package com.baris.screenshotvault.feature.share

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.share.Outbox
import com.baris.screenshotvault.data.export.Exporter
import com.baris.screenshotvault.data.export.ReportTable
import com.baris.screenshotvault.core.premium.PremiumFeature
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
    class Ready(val files: List<File>, val mimeType: String) : Parcel
}

@HiltViewModel
class ShareViewModel @Inject constructor(private val exporter: Exporter) : ViewModel() {
    private val mutableParcel = MutableStateFlow<Parcel?>(null)
    val parcel = mutableParcel.asStateFlow()
    private var job: Job? = null

    fun images(ids: Collection<Long>, mimeType: String = "image/*") = make(mimeType) { exporter.copies(ids) }

    fun pdf(ids: Collection<Long>) = make("application/pdf") { listOf(exporter.pdf(ids, "Screenshot Vault ${LocalDate.now()}")) }

    fun report(table: ReportTable, ids: Collection<Long>, name: String) = make("application/pdf") { listOf(exporter.report(table, ids, name)) }

    fun table(content: String, name: String) = make("text/csv") { listOf(exporter.text(content, "$name.csv")) }

    fun cancel() {
        job?.cancel()
        mutableParcel.value = null
    }

    private fun make(mimeType: String, build: suspend () -> List<File>) {
        if (mutableParcel.value == Parcel.Busy) return
        mutableParcel.value = Parcel.Busy
        job = viewModelScope.launch {
            mutableParcel.value = try {
                build().let { if (it.isEmpty()) Parcel.Failed else Parcel.Ready(it, mimeType) }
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
            is Parcel.Ready -> if (!Outbox.share(context, current.files, current.mimeType)) context.say(R.string.share_failed)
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

/** The ways to share one image. */
@Composable
fun ShareChoice(onDismiss: () -> Unit, onPlain: () -> Unit, onSafe: () -> Unit, onPdf: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.share)) },
        text = {
            Column {
                Way(R.string.share_plain, R.string.share_plain_text, R.drawable.ic_share, null) { onDismiss(); onPlain() }
                Way(R.string.share_safe, R.string.share_safe_text, R.drawable.ic_shield, PremiumFeature.SAFE_SHARE) { onDismiss(); onSafe() }
                Way(R.string.share_pdf, R.string.share_pdf_text, R.drawable.ic_receipt, PremiumFeature.PDF) { onDismiss(); onPdf() }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Way(title: Int, text: Int, icon: Int, feature: PremiumFeature?, onClick: () -> Unit) {
    GroupRow(stringResource(title), Modifier.clickable(onClick = onClick), icon, stringResource(text)) {
        if (feature != null) PremiumMark(feature)
    }
}
