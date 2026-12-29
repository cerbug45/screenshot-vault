package com.baris.screenshotvault.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.premium.AdPlacement
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.OcrProgress
import com.baris.screenshotvault.feature.category.icon
import com.baris.screenshotvault.feature.category.label
import com.baris.screenshotvault.feature.gallery.ScreenshotGrid
import com.baris.screenshotvault.feature.premium.AdBanner
import com.baris.screenshotvault.feature.smart.AlbumRules
import com.baris.screenshotvault.feature.smart.SaveAsAlbum

const val TAG_SEARCH_FIELD = "search-field"

/** [focus] opens the keyboard at once; [onFocused] says that it has been done, so that coming back does not repeat it. */
@Composable
fun SearchRoute(
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    focus: Boolean = false,
    onFocused: () -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val choices by viewModel.choices.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val asGrid by viewModel.asGrid.collectAsStateWithLifecycle()
    var saving by rememberSaveable { mutableStateOf(false) }
    val listen = rememberVoiceInput(viewModel::setQuery)
    val open: (Long) -> Unit = {
        viewModel.remember()
        onOpen(it)
    }
    val focusManager = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    LaunchedEffect(focus) {
        if (focus) {
            requester.requestFocus()
            onFocused()
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.padding(start = 4.dp, end = ScreenEdge, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
            SearchField(
                query,
                viewModel::setQuery,
                onSearch = {
                    viewModel.remember()
                    focusManager.clearFocus()
                },
                onVoice = listen,
                modifier = Modifier.weight(1f).focusRequester(requester),
            )
        }
        SearchFilterRow(choices, suggestions, viewModel::choose)
        progress?.let { Progress(it, viewModel::retryFailedOcr) }
        when (val current = state) {
            SearchState.Idle -> Start(suggestions, recent, viewModel::forget, viewModel::forgetAll) {
                viewModel.setQuery(it)
                focusManager.clearFocus()
            }
            SearchState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            SearchState.Error -> EmptyState(R.drawable.ic_broken, stringResource(R.string.search_error)) {
                FilledTonalButton(onClick = viewModel::retry) { Text(stringResource(R.string.retry)) }
            }
            SearchState.NoResults -> EmptyState(R.drawable.ic_search, stringResource(R.string.search_no_results))
            is SearchState.Results -> {
                ResultsHeader(current, asGrid, viewModel::showAsGrid) { saving = true }
                if (saving) {
                    SaveAsAlbum(
                        query,
                        AlbumRules(current.corrected ?: query, choices.category, choices.format, period = choices.period, favoritesOnly = choices.favoritesOnly),
                        onDismiss = { saving = false },
                    )
                }
                if (asGrid) {
                    ScreenshotGrid(current.items, open, onEndReached = viewModel::loadMore)
                } else {
                    ResultList(current.hits, open, onEndReached = viewModel::loadMore)
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onVoice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        placeholder = { Text(stringResource(R.string.home_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.search_clear))
                }
            } else {
                IconButton(onClick = onVoice) {
                    Icon(painterResource(R.drawable.ic_mic), stringResource(R.string.search_voice))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        modifier = modifier.fillMaxWidth().testTag(TAG_SEARCH_FIELD),
    )
}

/** Before anything is typed: what can be searched for, and a few searches that will find something. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Start(
    suggestions: List<CatalogCategory>,
    recent: List<String>,
    onForget: (String) -> Unit,
    onForgetAll: () -> Unit,
    onSuggestion: (String) -> Unit,
) {
    if (suggestions.isEmpty() && recent.isEmpty()) {
        EmptyState(R.drawable.ic_search, stringResource(R.string.empty_search)) { ScriptsNote() }
        return
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = ScreenEdge),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.empty_search), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            stringResource(R.string.search_example),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (recent.isNotEmpty()) {
            SectionTitle(
                stringResource(R.string.search_history_title), action = stringResource(R.string.albums_clear_selection),
                onAction = onForgetAll,
            )
            Group {
                recent.forEach { search ->
                    GroupRow(search, Modifier.clickable { onSuggestion(search) }, icon = R.drawable.ic_history) {
                        IconButton(onClick = { onForget(search) }) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.search_forget, search), Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
        if (suggestions.isNotEmpty()) SectionTitle(stringResource(R.string.search_suggestions), Modifier.padding(top = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            suggestions.forEach { category ->
                val label = stringResource(category.label)
                SuggestionChip(
                    onClick = { onSuggestion(label) },
                    label = { Text(label) },
                    icon = { Icon(painterResource(category.icon), contentDescription = null, Modifier.size(18.dp)) },
                    shape = CircleShape,
                )
            }
        }
        ScriptsNote(Modifier.padding(top = 16.dp))
        AdBanner(AdPlacement.SEARCH, Modifier.padding(top = 28.dp, bottom = 24.dp))
    }
}

@Composable
private fun ScriptsNote(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.search_scripts_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** Results can only include screenshots that have been read, so say how far that has got. */
@Composable
private fun Progress(progress: OcrProgress, onRetryFailed: () -> Unit) {
    if (progress.waiting > 0) {
        Column(Modifier.padding(start = ScreenEdge, end = ScreenEdge, bottom = 12.dp)) {
            Text(
                stringResource(R.string.ocr_progress, progress.completed, progress.total),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinearProgressIndicator(
                progress = { (progress.completed + progress.failed).toFloat() / progress.total },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
    }
    if (progress.failed > 0) {
        Row(Modifier.fillMaxWidth().padding(start = ScreenEdge, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.ocr_failed_count, progress.failed, progress.failed),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetryFailed) { Text(stringResource(R.string.retry)) }
        }
    }
}
