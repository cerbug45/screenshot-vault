package com.baris.screenshotvault.feature.reminder

import android.content.pm.PackageManager
import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.LifeDao
import com.baris.screenshotvault.core.database.OrganizerDao
import com.baris.screenshotvault.core.database.ReminderDao
import com.baris.screenshotvault.core.database.ReminderEntity
import com.baris.screenshotvault.core.designsystem.Loading
import com.baris.screenshotvault.core.designsystem.ChoiceField
import com.baris.screenshotvault.core.designsystem.DayField
import com.baris.screenshotvault.core.designsystem.EditDialog
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.MoreMenu
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.designsystem.TextFieldRow
import com.baris.screenshotvault.core.designsystem.TimeField
import com.baris.screenshotvault.core.designsystem.shown
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.ReminderIdea
import com.baris.screenshotvault.core.insight.ReminderIdeas
import com.baris.screenshotvault.core.insight.ReminderReason
import com.baris.screenshotvault.core.insight.RepeatRule
import com.baris.screenshotvault.data.reminder.ReminderCenter
import com.baris.screenshotvault.feature.detail.documentType
import com.baris.screenshotvault.feature.search.label
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@get:StringRes
val RepeatRule.label: Int
    get() = when (this) {
        RepeatRule.NONE -> R.string.repeat_none
        RepeatRule.DAILY -> R.string.repeat_daily
        RepeatRule.WEEKLY -> R.string.repeat_weekly
        RepeatRule.MONTHLY -> R.string.repeat_monthly
        RepeatRule.YEARLY -> R.string.repeat_yearly
    }

@get:StringRes
val ReminderReason.label: Int
    get() = when (this) {
        ReminderReason.WARRANTY -> R.string.idea_warranty
        ReminderReason.DUE -> R.string.idea_due
        ReminderReason.DEPARTURE -> R.string.idea_departure
        ReminderReason.STAY -> R.string.idea_stay
        ReminderReason.EVENT -> R.string.idea_event
        ReminderReason.APPOINTMENT -> R.string.idea_appointment
        ReminderReason.EXPIRY -> R.string.idea_expiry
    }

private fun Long.time(): LocalDateTime = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDateTime()

private fun LocalDateTime.millis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** A reminder that is being made or changed; nothing is stored before the user saves it. */
data class ReminderDraft(val title: String, val at: LocalDateTime, val rule: RepeatRule = RepeatRule.NONE, val imageId: Long? = null, val productId: Long? = null, val id: Long = 0)

data class RemindersState(val open: List<ReminderEntity>, val done: List<ReminderEntity>, val ideas: List<ReminderIdea>)

@HiltViewModel
class RemindersViewModel @Inject constructor(
    dao: ReminderDao,
    life: LifeDao,
    private val organizer: OrganizerDao,
    private val center: ReminderCenter,
) : ViewModel() {
    val state: StateFlow<RemindersState?> = combine(
        dao.observeOpen(), dao.observeDone(), life.observeDocuments(DATED), life.observeProducts(), organizer.observeDismissals(),
    ) { open, done, documents, products, dismissed ->
        RemindersState(open, done, ReminderIdeas.of(documents, products, open + done, dismissed.toSet(), LocalDateTime.now()))
    }
        .catch { emit(RemindersState(emptyList(), emptyList(), emptyList())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val isAllowed: Boolean get() = center.isAllowed

    fun save(draft: ReminderDraft) = run {
        val title = draft.title.trim()
        if (draft.id == 0L) {
            center.add(
                ReminderEntity(
                    title = title, dueAt = draft.at.millis(), repeatRule = draft.rule.name, screenshotId = draft.imageId, productId = draft.productId,
                    createdAt = System.currentTimeMillis(),
                ),
            )
        } else {
            center.change(draft.id, title, draft.at.millis(), draft.rule)
        }
    }

    fun done(id: Long) = run { center.done(id) }

    fun reopen(id: Long) = run { center.reopen(id) }

    fun delete(id: Long) = run { center.delete(id) }

    fun dismiss(idea: ReminderIdea) = run { organizer.dismiss(idea.key) }

    private fun run(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Nothing was written; the screen shows what there is.
            }
        }
    }

    private companion object {
        val DATED = listOf(
            DocumentType.WARRANTY, DocumentType.INVOICE, DocumentType.IDENTITY, DocumentType.FLIGHT, DocumentType.TRANSPORT, DocumentType.HOTEL,
            DocumentType.EVENT, DocumentType.APPOINTMENT,
        ).map { it.name }
    }
}

@Composable
private fun title(reason: ReminderReason, name: String?): String = stringResource(reason.label).let { if (name == null) it else "$it: $name" }

@Composable
fun RemindersRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: RemindersViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf<ReminderDraft?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.reminders_title), onBack)
        val current = state ?: return@Column Loading()
        if (current.open.isEmpty() && current.done.isEmpty() && current.ideas.isEmpty()) {
            EmptyState(R.drawable.ic_bell, stringResource(R.string.reminders_empty), Modifier.weight(1f))
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = ScreenEdge)) {
                if (current.open.isNotEmpty()) AllowNotifications(viewModel)
                val now = System.currentTimeMillis()
                val (overdue, coming) = current.open.partition { it.dueAt <= now }
                val edit: (ReminderEntity) -> Unit = {
                    draft = ReminderDraft(it.title, it.dueAt.time(), RepeatRule.entries.firstOrNull { rule -> rule.name == it.repeatRule } ?: RepeatRule.NONE, it.screenshotId, it.productId, it.id)
                }
                Reminders(R.string.reminders_overdue, overdue, viewModel, onOpen, edit)
                Reminders(R.string.reminders_open, coming, viewModel, onOpen, edit)
                if (current.ideas.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.smart_suggested))
                    current.ideas.forEach { idea ->
                        val name = title(idea.reason, idea.name)
                        Idea(name, idea, { viewModel.dismiss(idea) }) { draft = ReminderDraft(name, idea.at, imageId = idea.imageId, productId = idea.productId) }
                    }
                }
                Reminders(R.string.reminders_finished, current.done, viewModel, onOpen, edit)
                Text(
                    stringResource(R.string.reminders_late_note), Modifier.padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Button({ draft = newDraft() }, Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.reminder_add))
        }
    }
    draft?.let { ReminderEditor(it, { draft = null }) { changed -> draft = null; viewModel.save(changed) } }
}

private fun newDraft() = ReminderDraft("", LocalDate.now().plusDays(1).atTime(9, 0))

@Composable
private fun AllowNotifications(viewModel: RemindersViewModel) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(viewModel.isAllowed) }
    // The user may have changed it in the settings meanwhile.
    LifecycleResumeEffect(Unit) {
        allowed = viewModel.isAllowed
        onPauseOrDispose {}
    }
    if (allowed) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.reminders_off), Modifier.weight(1f), MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        TextButton({ context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }) {
            Text(stringResource(R.string.reminders_turn_on))
        }
    }
}

@Composable
private fun Reminders(@StringRes title: Int, reminders: List<ReminderEntity>, viewModel: RemindersViewModel, onOpen: (Long) -> Unit, onEdit: (ReminderEntity) -> Unit) {
    if (reminders.isEmpty()) return
    val context = LocalContext.current
    SectionTitle(stringResource(title))
    Group {
        reminders.forEach { reminder ->
            val isDone = reminder.doneAt != null
            val name = stringResource(if (isDone) R.string.reminder_reopen else R.string.reminder_done)
            Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(isDone, { if (it) viewModel.done(reminder.id) else viewModel.reopen(reminder.id) }, Modifier.semantics { contentDescription = "$name: ${reminder.title}" })
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(reminder.title, style = MaterialTheme.typography.bodyLarge, textDecoration = if (isDone) TextDecoration.LineThrough else null)
                    val rule = RepeatRule.entries.firstOrNull { it.name == reminder.repeatRule }?.takeIf { it != RepeatRule.NONE }
                    Text(
                        listOfNotNull(reminder.dueAt.time().shown(), rule?.let { stringResource(it.label) }).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val start = reminder.dueAt.time()
                val menu = listOfNotNull(
                    reminder.screenshotId?.let { id -> stringResource(R.string.vault_source) to { onOpen(id) } },
                    stringResource(R.string.edit) to { onEdit(reminder) },
                    stringResource(R.string.calendar_add) to { addToCalendar(context, CalendarEvent(reminder.title, start, start.plusHours(1), false)) },
                    stringResource(R.string.delete) to { viewModel.delete(reminder.id) },
                )
                MoreMenu(*menu.toTypedArray())
            }
        }
    }
}

@Composable
private fun Idea(name: String, idea: ReminderIdea, onDismiss: () -> Unit, onAdd: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_bulb), null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.idea_when, idea.day.shown(), idea.at.toLocalDate().shown()),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onAdd) { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.reminder_add) + ": " + name) }
        IconButton(onDismiss) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.smart_dismiss, name), Modifier.size(18.dp)) }
    }
}

/** Asks for the permission to notify when the first reminder is saved, which is when it is clear what it is for. */
@Composable
fun ReminderEditor(draft: ReminderDraft, onDismiss: () -> Unit, onSave: (ReminderDraft) -> Unit) {
    var title by rememberSaveable { mutableStateOf(draft.title) }
    var day by rememberSaveable { mutableStateOf(draft.at.toLocalDate().toEpochDay()) }
    var minute by rememberSaveable { mutableStateOf(draft.at.toLocalTime().toSecondOfDay() / 60) }
    var rule by rememberSaveable { mutableStateOf(draft.rule) }
    val at = LocalDate.ofEpochDay(day).atStartOfDay().plusMinutes(minute.toLong())
    // Whatever the answer: the reminder is kept and shown in the app.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onSave(draft.copy(title = title, at = at, rule = rule)) }
    val context = LocalContext.current
    EditDialog(
        stringResource(if (draft.id == 0L) R.string.reminder_add else R.string.reminder_edit), onDismiss, canSave = title.isNotBlank() && (at.isAfter(LocalDateTime.now()) || rule != RepeatRule.NONE),
        onSave = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                onSave(draft.copy(title = title, at = at, rule = rule))
            }
        },
    ) {
        TextFieldRow(stringResource(R.string.reminder_title_field), title, { title = it })
        DayField(stringResource(R.string.field_date), LocalDate.ofEpochDay(day), { day = it.toEpochDay() })
        TimeField(stringResource(R.string.field_time), LocalTime.ofSecondOfDay(minute * 60L)) { minute = it.toSecondOfDay() / 60 }
        ChoiceField(stringResource(R.string.reminder_repeat), rule, RepeatRule.entries, { stringResource(it.label) }) { rule = it }
    }
}

/** On the detail screen: a reminder and a calendar entry for the date in a document. Nothing is made without a touch. */
@Composable
fun DocumentDates(document: DocumentEntity, viewModel: RemindersViewModel = hiltViewModel()) {
    if (document.day == null && document.endDay == null) return
    val context = LocalContext.current
    var draft by remember { mutableStateOf<ReminderDraft?>(null) }
    val idea = remember(document) { ReminderIdeas.document(document, LocalDateTime.now()) }
    val name = idea?.let { title(it.reason, it.name) } ?: listOfNotNull(document.documentType.label?.let { stringResource(it) }, document.merchant).joinToString(": ")
    TextButton({ draft = ReminderDraft(name, idea?.at ?: newDraft().at, imageId = document.screenshotId) }) { Text(stringResource(R.string.reminder_add)) }
    calendarEvent(document, name)?.takeIf { document.documentType.travel || document.documentType == DocumentType.APPOINTMENT }?.let { event ->
        TextButton({ addToCalendar(context, event) }) { Text(stringResource(R.string.calendar_add)) }
    }
    draft?.let { ReminderEditor(it, { draft = null }) { changed -> draft = null; viewModel.save(changed) } }
}

/** On the screen of a product with a warranty. */
@Composable
fun WarrantyReminderButton(name: String, end: LocalDate, imageId: Long?, productId: Long, viewModel: RemindersViewModel = hiltViewModel()) {
    if (end.isBefore(LocalDate.now())) return
    var draft by remember { mutableStateOf<ReminderDraft?>(null) }
    val about = title(ReminderReason.WARRANTY, name)
    TextButton({
        draft = ReminderDraft(about, maxOf(end.minusDays(14), LocalDate.now().plusDays(1)).atTime(9, 0), imageId = imageId, productId = productId)
    }) { Text(stringResource(R.string.reminder_add)) }
    draft?.let { ReminderEditor(it, { draft = null }) { changed -> draft = null; viewModel.save(changed) } }
}
