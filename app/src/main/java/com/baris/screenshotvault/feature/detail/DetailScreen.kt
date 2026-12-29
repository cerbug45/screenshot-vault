package com.baris.screenshotvault.feature.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import com.baris.screenshotvault.feature.reminder.DocumentDates
import com.baris.screenshotvault.feature.product.AddProductButton
import com.baris.screenshotvault.feature.vault.VaultNotices
import com.baris.screenshotvault.core.designsystem.MoreMenu
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.feature.vault.SensitiveSection
import com.baris.screenshotvault.feature.relation.RelatedSection
import android.content.Context
import android.os.Build
import android.text.format.Formatter
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.style.TextOverflow
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.premium.PremiumFeature
import com.baris.screenshotvault.feature.premium.premiumGate
import com.baris.screenshotvault.feature.share.ShareChoice
import com.baris.screenshotvault.feature.share.ShareStatus
import com.baris.screenshotvault.feature.share.ShareViewModel
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.security.copySensitive
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.OcrError
import com.baris.screenshotvault.domain.model.OcrStatus
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.feature.category.CategorySection
import java.text.DateFormat
import java.util.Date

@Composable
fun DetailRoute(
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    onRelations: (Long) -> Unit,
    onProduct: (Long) -> Unit,
    onSafeShare: (Long) -> Unit,
    viewModel: DetailViewModel = hiltViewModel(),
    sharing: ShareViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    val failed by viewModel.actionFailed.collectAsStateWithLifecycle()
    val outdated by viewModel.subcategoryOutdated.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val visual by viewModel.visual.collectAsStateWithLifecycle()
    val document by viewModel.document.collectAsStateWithLifecycle()
    var moving by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var share by rememberSaveable { mutableStateOf(false) }
    val pdf = premiumGate(PremiumFeature.PDF)

    LaunchedEffect(deleted) { if (deleted) onBack() }
    VaultNotices(onMoved = onBack)

    val item = (state as? DetailState.Content)?.screenshot
    var zoomed by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(item?.displayName.orEmpty(), onBack) {
                if (item != null) MoreMenu(stringResource(R.string.vault_move) to { moving = true })
            }
            when (state) {
                DetailState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                DetailState.Missing -> EmptyState(R.drawable.ic_broken, stringResource(R.string.detail_missing))
                is DetailState.Content -> Unit
            }
            if (item != null) {
                Detail(
                    item,
                    onRetryOcr = viewModel::retryOcr,
                    onCategory = viewModel::setCategory,
                    onSubcategory = viewModel::setSubcategory,
                    onRecalculate = viewModel::recalculateCategory,
                    outdated = outdated,
                    summary = {
                        SensitiveSection(item, document?.documentType ?: DocumentType.NONE, moving, { moving = false })
                        SummarySection(item, visual)
                        document?.let {
                            SectionTitle(stringResource(R.string.doc_title), Modifier.padding(top = 8.dp))
                            DocumentSection(it, viewModel::saveDocument)
                            FlowRow {
                                AddProductButton(it, item.text, onProduct)
                                DocumentDates(it)
                            }
                        }
                    },
                    tags = {
                        TagSection(tags, viewModel::addTag, viewModel::removeTag, viewModel::restoreTag)
                        RelatedSection(onOpen, onAll = { onRelations(item.id) })
                    },
                    onZoom = { zoomed = true },
                    onOutdated = viewModel::reportOutdatedSubcategory,
                    onOutdatedDismiss = viewModel::dismissOutdatedSubcategory,
                    modifier = Modifier.weight(1f),
                )
                DetailBar(
                    item,
                    failed = failed,
                    onFavorite = { viewModel.setFavorite(!item.isFavorite) },
                    onShare = { share = true },
                    onDelete = { confirmDelete = true },
                )
            }
        }

        if (zoomed && item != null) ZoomViewer(item) { zoomed = false }
    }

    ShareStatus(sharing)
    if (share && item != null) {
        ShareChoice(
            { share = false }, onPlain = { sharing.images(listOf(item.id), item.mimeType) }, onSafe = { onSafeShare(item.id) },
            onPdf = { pdf { sharing.pdf(listOf(item.id)) } },
        )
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
internal fun Detail(
    item: Screenshot,
    onRetryOcr: () -> Unit,
    onCategory: (CatalogCategory) -> Unit,
    onSubcategory: (CatalogCategory, Subcategory?) -> Unit,
    onRecalculate: () -> Unit,
    outdated: Boolean,
    onOutdated: () -> Unit,
    onOutdatedDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onZoom: () -> Unit = {},
    summary: @Composable () -> Unit,
    tags: @Composable () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Picture(item, onZoom)
        SectionTitle(stringResource(R.string.summary_title), Modifier.padding(top = 8.dp))
        summary()
        SectionTitle(stringResource(R.string.category_title), Modifier.padding(top = 8.dp))
        CategorySection(item, onCategory, onSubcategory, onRecalculate, outdated, onOutdated, onOutdatedDismiss)
        if (item.text.isNotBlank()) {
            SectionTitle(stringResource(R.string.ocr_title), Modifier.padding(top = 8.dp))
            TextInside(item.text)
        }
        SectionTitle(stringResource(R.string.tags_title), Modifier.padding(top = 8.dp))
        tags()
        if (item.ocrStatus == OcrStatus.FAILED) ReadFailure(item, onRetryOcr)
        Text(
            stringResource(
                R.string.detail_added,
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.dateAdded)),
            ) + "\n" + stringResource(R.string.detail_size, Formatter.formatFileSize(context, item.fileSize)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

private const val FEW_LINES = 5

/** What was read, a few lines of it until more is asked for. Parts of it can be marked and copied. */
@Composable
private fun TextInside(text: String) {
    var whole by rememberSaveable { mutableStateOf(false) }
    var isLong by remember(text) { mutableStateOf(false) }
    Group {
        SelectionContainer(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(
                text, maxLines = if (whole) Int.MAX_VALUE else FEW_LINES, overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!whole) isLong = it.hasVisualOverflow },
            )
        }
        if (isLong) {
            TextButton({ whole = !whole }, Modifier.padding(horizontal = 8.dp)) { Text(stringResource(if (whole) R.string.text_less else R.string.text_more)) }
        }
    }
}

private val PICTURE_EDGE = 12.dp
private val PICTURE_HEIGHT = 432.dp

/** As large as its shape allows, up to a height that still shows there is more below. */
@Composable
private fun Picture(item: Screenshot, onClick: () -> Unit) {
    var unavailable by remember(item.uri) { mutableStateOf(false) }
    val ratio = if (item.width > 0 && item.height > 0) item.width.toFloat() / item.height else 0.75f
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(enabled = !unavailable, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = item.uri,
            contentDescription = item.displayName,
            contentScale = ContentScale.Fit,
            onError = { unavailable = true },
            onSuccess = { unavailable = false },
            modifier = Modifier.padding(PICTURE_EDGE)
                .heightIn(max = PICTURE_HEIGHT)
                .aspectRatio(ratio, matchHeightConstraintsFirst = (maxWidth - PICTURE_EDGE * 2) / ratio > PICTURE_HEIGHT)
                .clip(MaterialTheme.shapes.small),
        )
        if (unavailable) {
            Text(
                stringResource(R.string.image_unavailable),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp),
            )
        }
    }
}

/** What can be done with the image, always in reach of the thumb. */
@Composable
internal fun DetailBar(item: Screenshot, failed: Boolean, onFavorite: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    if (failed) {
        Text(
            stringResource(R.string.error_unknown),
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).height(IntrinsicSize.Min)) {
        BarAction(
            if (item.isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
            stringResource(if (item.isFavorite) R.string.unfavorite else R.string.favorite),
            onFavorite,
        )
        BarAction(R.drawable.ic_share, stringResource(R.string.share), onShare)
        BarAction(
            R.drawable.ic_copy,
            stringResource(R.string.ocr_copy),
            { copy(context, item.text) },
            enabled = item.ocrStatus == OcrStatus.COMPLETED && item.text.isNotBlank(),
        )
        BarAction(R.drawable.ic_delete, stringResource(R.string.delete), onDelete)
    }
}

@Composable
private fun RowScope.BarAction(@DrawableRes icon: Int, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.weight(1f).fillMaxHeight(),
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
    ) {
        // From the top, so that the icons stay in line when one of the names needs two lines.
        Column(
            Modifier.fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(painterResource(icon), contentDescription = null)
            Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
    }
}

/** A failure to read the text, with a way to try again. */
@Composable
private fun ReadFailure(item: Screenshot, onRetry: () -> Unit) {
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
    FilledTonalButton(onClick = onRetry) { Text(stringResource(R.string.ocr_retry)) }
}

private fun copy(context: Context, text: String) {
    copySensitive(context, context.getString(R.string.ocr_title), text)
    // Android 13 and later show their own confirmation.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, R.string.ocr_copied, Toast.LENGTH_SHORT).show()
    }
}
