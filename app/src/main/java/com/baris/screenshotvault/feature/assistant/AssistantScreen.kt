package com.baris.screenshotvault.feature.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.shown
import com.baris.screenshotvault.core.designsystem.shownMoney
import com.baris.screenshotvault.data.insight.Answer
import com.baris.screenshotvault.data.insight.ArchiveAssistant
import com.baris.screenshotvault.data.insight.Finding
import com.baris.screenshotvault.data.insight.Source
import com.baris.screenshotvault.feature.category.label
import com.baris.screenshotvault.feature.detail.documentType
import com.baris.screenshotvault.feature.detail.shownTime
import com.baris.screenshotvault.feature.gallery.ScreenshotThumbnail
import com.baris.screenshotvault.feature.search.label
import com.baris.screenshotvault.feature.search.rememberVoiceInput
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One question. [answer] is null while it is being worked out, or for good if that [failed]. */
data class Turn(val question: String, val answer: Answer? = null, val failed: Boolean = false)

@HiltViewModel
class AssistantViewModel @Inject constructor(private val assistant: ArchiveAssistant) : ViewModel() {
    // Kept only while the screen is: questions about private images are not written down anywhere.
    private val mutableTurns = MutableStateFlow<List<Turn>>(emptyList())
    val turns = mutableTurns.asStateFlow()

    fun ask(text: String) {
        val question = text.trim()
        if (question.isEmpty() || turns.value.lastOrNull()?.let { it.answer == null && !it.failed } == true) return
        val previous = turns.value.lastOrNull { it.answer != null }?.answer?.asked
        mutableTurns.update { it + Turn(question) }
        viewModelScope.launch {
            val turn = try {
                Turn(question, assistant.answer(question, previous))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Turn(question, failed = true)
            }
            mutableTurns.update { it.dropLast(1) + turn }
        }
    }
}

@Composable
fun AssistantRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: AssistantViewModel = hiltViewModel()) {
    val turns by viewModel.turns.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val ask: (String) -> Unit = {
        viewModel.ask(it)
        text = ""
        focus.clearFocus()
    }
    val listen = rememberVoiceInput(ask)
    LaunchedEffect(turns.size, turns.lastOrNull()?.answer) { if (turns.isNotEmpty()) list.animateScrollToItem(turns.lastIndex) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.assistant_title), onBack)
        LazyColumn(
            Modifier.weight(1f), list, contentPadding = PaddingValues(start = ScreenEdge, end = ScreenEdge, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (turns.isEmpty()) item { Start(ask) }
            itemsIndexed(turns) { _, turn -> Exchange(turn, onOpen) }
        }
        OutlinedTextField(
            text, { if (it.length <= 200) text = it },
            Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp),
            placeholder = { Text(stringResource(R.string.assistant_hint)) },
            shape = CircleShape, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { ask(text) }),
            trailingIcon = {
                if (text.isBlank()) {
                    IconButton(listen) { Icon(painterResource(R.drawable.ic_mic), stringResource(R.string.search_voice)) }
                } else {
                    FilledIconButton({ ask(text) }, Modifier.padding(end = 4.dp)) { Icon(painterResource(R.drawable.ic_send), stringResource(R.string.assistant_send)) }
                }
            },
        )
    }
}

@Composable
private fun Start(onAsk: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.assistant_about), color = MaterialTheme.colorScheme.onSurfaceVariant)
        listOf(R.string.assistant_try_1, R.string.assistant_try_2, R.string.assistant_try_3, R.string.assistant_try_4).forEach { id ->
            val question = stringResource(id)
            Surface({ onAsk(question) }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Box(Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp), Alignment.CenterStart) { Text(question) }
            }
        }
    }
}

@Composable
private fun Exchange(turn: Turn, onOpen: (Long) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            Modifier.align(Alignment.End).widthIn(max = 300.dp), MaterialTheme.shapes.large, MaterialTheme.colorScheme.primaryContainer,
        ) { Text(turn.question, Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(vertical = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp)) {
                val inside = Modifier.padding(horizontal = 16.dp)
                val answer = turn.answer
                when {
                    turn.failed -> Text(stringResource(R.string.error_unknown), inside, MaterialTheme.colorScheme.error)
                    answer == null -> CircularProgressIndicator(inside.size(24.dp), strokeWidth = 2.dp)
                    else -> {
                        answer.findings.forEachIndexed { index, finding ->
                            finding.shown().forEach {
                                Text(it, inside, style = if (index == 0) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (answer.sources.isNotEmpty()) Sources(answer, onOpen)
                    }
                }
            }
        }
    }
}

@Composable
private fun Sources(answer: Answer, onOpen: (Long) -> Unit) {
    Text(
        stringResource(R.string.answer_sources), Modifier.padding(start = 16.dp, top = 4.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
    )
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(answer.sources, key = { it.screenshot.id }) { SourceCard(it, onOpen) }
        if (answer.more > 0) {
            item {
                Box(Modifier.width(84.dp).aspectRatio(3f / 4f), Alignment.Center) {
                    Text(stringResource(R.string.answer_more, answer.more), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SourceCard(source: Source, onOpen: (Long) -> Unit) {
    Column(Modifier.width(96.dp), Arrangement.spacedBy(2.dp)) {
        ScreenshotThumbnail(source.screenshot, onOpen, Modifier.fillMaxWidth().aspectRatio(3f / 4f))
        val document = source.document
        val lines = listOfNotNull(
            document?.merchant ?: document?.documentType?.label?.let { stringResource(it) } ?: source.screenshot.category?.let { stringResource(it.label) },
            document?.totalMinor?.let { shownMoney(it, document.currency) }, document?.day?.let { LocalDate.ofEpochDay(it).shown() },
        )
        lines.forEach {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A finding in words. */
@Composable
private fun Finding.shown(): List<String> = when (this) {
    is Finding.Images -> listOf(pluralStringResource(R.plurals.answer_images, count, count))
    is Finding.Total -> listOfNotNull(
        pluralStringResource(R.plurals.answer_total, documents, documents, amounts.joinToString(" + ") { shownMoney(it.minor, it.currency) }),
        spending?.let { stringResource(R.string.answer_spending, stringResource(it.label)) },
    )
    is Finding.WithoutAmount -> listOf(pluralStringResource(R.plurals.answer_without_amount, count, count))
    is Finding.CountedOnce -> listOf(pluralStringResource(R.plurals.answer_counted_once, count, count))
    is Finding.Day -> listOf(stringResource(R.string.answer_day, listOfNotNull(day.shown(), minute?.let(::shownTime)).joinToString(" ")))
    is Finding.Ends -> listOf(stringResource(R.string.answer_ends, day.shown()))
    is Finding.Span -> listOf(stringResource(R.string.answer_span, from.shown(), to.shown()))
    is Finding.InCategory -> listOf("${stringResource(category.label)}: $count")
    is Finding.LeftOut -> listOf(stringResource(R.string.answer_left_out, words))
    Finding.NoDate -> listOf(stringResource(R.string.answer_no_date))
    Finding.NoAmount -> listOf(stringResource(R.string.answer_no_amount))
    Finding.Nothing -> listOf(stringResource(R.string.answer_nothing))
    Finding.NotUnderstood -> listOf(stringResource(R.string.answer_not_understood))
}
