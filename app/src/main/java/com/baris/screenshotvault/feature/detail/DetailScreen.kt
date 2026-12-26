package com.baris.screenshotvault.feature.detail

import com.baris.screenshotvault.feature.category.CategorySection
import com.baris.screenshotvault.domain.model.CatalogCategory
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.baris.screenshotvault.R
import com.baris.screenshotvault.domain.model.OcrError
import com.baris.screenshotvault.domain.model.OcrStatus
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.Subcategory
import java.text.DateFormat
import java.util.Date

@Composable
fun DetailRoute(onBack: () -> Unit, viewModel: DetailViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    val failed by viewModel.actionFailed.collectAsStateWithLifecycle()
    val outdated by viewModel.subcategoryOutdated.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(deleted) { if (deleted) onBack() }

    Column(Modifier.fillMaxSize()) {
        IconButton(onClick = onBack, modifier = Modifier.padding(8.dp)) {
            Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.back))
        }
        when (val current = state) {
            DetailState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            DetailState.Missing -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text(stringResource(R.string.detail_missing))
            }
            is DetailState.Content -> Detail(
                current.screenshot,
                failed = failed,
                onFavorite = { viewModel.setFavorite(!current.screenshot.isFavorite) },
                onDelete = { confirmDelete = true },
                onRetryOcr = viewModel::retryOcr,
                onCategory = viewModel::setCategory,
                onSubcategory = viewModel::setSubcategory,
                onRecalculate = viewModel::recalculateCategory,
                outdated = outdated,
                tags = { TagSection(tags, viewModel::addTag, viewModel::removeTag, viewModel::restoreTag) },
                onOutdated = viewModel::reportOutdatedSubcategory,
                onOutdatedDismiss = viewModel::dismissOutdatedSubcategory,
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_message)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; viewModel.delete() }) {
                    Text(stringResource(R.string.delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun Detail(
    item: Screenshot,
    failed: Boolean,
    onFavorite: () -> Unit,
    onDelete: () -> Unit,
    onRetryOcr: () -> Unit,
    onCategory: (CatalogCategory) -> Unit,
    onSubcategory: (CatalogCategory, Subcategory?) -> Unit,
    onRecalculate: () -> Unit,
    outdated: Boolean,
    onOutdated: () -> Unit,
    onOutdatedDismiss: () -> Unit,
    tags: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var unavailable by remember(item.uri) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(440.dp), Alignment.Center) {
            AsyncImage(
                model = item.uri,
                contentDescription = item.displayName,
                contentScale = ContentScale.Fit,
                onError = { unavailable = true },
                onSuccess = { unavailable = false },
                modifier = Modifier.fillMaxSize(),
            )
            if (unavailable) Text(stringResource(R.string.image_unavailable), textAlign = TextAlign.Center)
        }
        Text(item.displayName, style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(
                R.string.detail_added,
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.dateAdded)),
            ),
        )
        Text(stringResource(R.string.detail_size, Formatter.formatFileSize(context, item.fileSize)))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(onClick = onFavorite) {
                Icon(
                    painterResource(if (item.isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border),
                    contentDescription = null,
                )
                Text(
                    stringResource(if (item.isFavorite) R.string.unfavorite else R.string.favorite),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            OutlinedButton(onClick = onDelete) {
                Icon(painterResource(R.drawable.ic_delete), contentDescription = null)
                Text(stringResource(R.string.delete), modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (failed) Text(stringResource(R.string.error_unknown), color = MaterialTheme.colorScheme.error)
        CategorySection(item, onCategory, onSubcategory, onRecalculate, outdated, onOutdated, onOutdatedDismiss)
        tags()
        RecognizedText(item, onRetryOcr)
    }
}

@Composable
private fun RecognizedText(item: Screenshot, onRetry: () -> Unit) {
    val context = LocalContext.current
    HorizontalDivider()
    Text(stringResource(R.string.ocr_title), style = MaterialTheme.typography.titleMedium)
    when (item.ocrStatus) {
        OcrStatus.PENDING, OcrStatus.PROCESSING -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(
                stringResource(
                    if (item.ocrStatus == OcrStatus.PENDING) R.string.ocr_pending else R.string.ocr_processing,
                ),
            )
        }
        OcrStatus.FAILED -> {
            Text(
                stringResource(
                    when (item.ocrError) {
                        OcrError.INACCESSIBLE -> R.string.ocr_error_inaccessible
                        OcrError.UNREADABLE -> R.string.ocr_error_unreadable
                        else -> R.string.ocr_error_unknown
                    },
                ),
                color = MaterialTheme.colorScheme.error,
            )
            OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.ocr_retry)) }
        }
        OcrStatus.COMPLETED -> if (item.text.isBlank()) {
            Text(stringResource(R.string.ocr_no_text))
        } else {
            FilledTonalButton(onClick = { copy(context, item.text) }) { Text(stringResource(R.string.ocr_copy)) }
            SelectionContainer { Text(item.text, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

private fun copy(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.ocr_title), text))
    // Android 13 and later show their own confirmation.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, R.string.ocr_copied, Toast.LENGTH_SHORT).show()
    }
}
