package com.baris.screenshotvault.feature.trip

import androidx.compose.ui.platform.LocalContext
import com.baris.screenshotvault.feature.reminder.addToCalendar
import com.baris.screenshotvault.feature.reminder.calendarEvent
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.LifeDao
import com.baris.screenshotvault.core.database.TripEntity
import com.baris.screenshotvault.core.designsystem.Loading
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.ConfirmDialog
import com.baris.screenshotvault.core.designsystem.DayField
import com.baris.screenshotvault.core.designsystem.EditDialog
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.MoreMenu
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.designsystem.TextFieldRow
import com.baris.screenshotvault.core.designsystem.shown
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.Trips
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.detail.documentType
import com.baris.screenshotvault.feature.detail.shownTime
import com.baris.screenshotvault.feature.gallery.ScreenshotThumbnail
import com.baris.screenshotvault.feature.search.label
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@get:DrawableRes
val DocumentType.travelIcon: Int
    get() = when (this) {
        DocumentType.FLIGHT -> R.drawable.ic_flight
        DocumentType.HOTEL -> R.drawable.ic_hotel
        DocumentType.TRANSPORT -> R.drawable.ic_train
        DocumentType.EVENT -> R.drawable.ic_event
        else -> R.drawable.ic_receipt
    }

private fun TripEntity.days(): String {
    val start = LocalDate.ofEpochDay(startDay)
    return if (startDay == endDay) start.shown() else "${start.shown()} – ${LocalDate.ofEpochDay(endDay).shown()}"
}

@HiltViewModel
class TripsViewModel @Inject constructor(dao: LifeDao) : ViewModel() {
    /** Each trip and how many documents it has; null until the database has answered. */
    val trips: StateFlow<List<Pair<TripEntity, Int>>?> = combine(dao.observeTrips(), dao.observeTripItems()) { trips, items ->
        val counts = items.groupingBy { it.tripId }.eachCount()
        trips.map { it to (counts[it.id] ?: 0) }
    }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun TripsRoute(onBack: () -> Unit, onTrip: (Long) -> Unit, viewModel: TripsViewModel = hiltViewModel()) {
    val trips by viewModel.trips.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.trips_title), onBack)
        val all = trips ?: return@Column Loading()
        if (all.isEmpty()) return@Column EmptyState(R.drawable.ic_trip, stringResource(R.string.trips_empty))
        val today = LocalDate.now().toEpochDay()
        val (coming, past) = all.partition { it.first.endDay >= today }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp)) {
            TripList(R.string.trips_coming, coming.sortedBy { it.first.startDay }, onTrip)
            TripList(R.string.trips_past, past, onTrip)
        }
    }
}

@Composable
private fun TripList(title: Int, trips: List<Pair<TripEntity, Int>>, onTrip: (Long) -> Unit) {
    if (trips.isEmpty()) return
    SectionTitle(stringResource(title))
    Group {
        trips.forEach { (trip, count) ->
            GroupRow(trip.name, Modifier.clickable { onTrip(trip.id) }, R.drawable.ic_trip, trip.days() + " · " + pluralStringResource(R.plurals.images_count, count, count)) { Chevron() }
        }
    }
}

/** One document of a trip, on the day it is about. */
data class TripStep(val image: Screenshot, val document: DocumentEntity?)

data class TripState(val trip: TripEntity?, val steps: List<TripStep>, val photos: List<Screenshot>, val others: List<TripStep>)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TripViewModel @Inject constructor(saved: SavedStateHandle, private val dao: LifeDao, repository: ScreenshotRepository) : ViewModel() {
    private val id: Long = checkNotNull(saved["id"])
    private val trip = dao.observeTrip(id)
    private val documents = dao.observeDocuments(Trips.types.map { it.name })

    private val photos = trip.flatMapLatest { trip ->
        if (trip == null) return@flatMapLatest flowOf(emptyList())
        fun start(day: Long) = LocalDate.ofEpochDay(day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        repository.observeByIds(dao.observePhotosBetween(start(trip.startDay), start(trip.endDay + 1)))
    }

    val state: StateFlow<TripState?> = combine(
        trip, dao.observeTripItems(), documents, photos,
        repository.observeByIds(combine(documents, dao.observeTripItems()) { documents, items -> (documents.map { it.screenshotId } + items.map { it.screenshotId }).distinct() }),
    ) { trip, items, documents, photos, images ->
        val byId = images.associateBy { it.id }
        val read = documents.associateBy { it.screenshotId }
        val inside = items.filter { it.tripId == id }.map { it.screenshotId }.toSet()
        fun steps(ids: Collection<Long>) = ids.mapNotNull { image -> byId[image]?.let { TripStep(it, read[image]) } }
            .sortedWith(compareBy({ it.document?.day ?: Long.MAX_VALUE }, { it.document?.minute ?: 0 }))
        TripState(trip, steps(inside), photos.filter { it.id !in inside }, steps(read.keys - inside))
    }
        .catch { emit(TripState(null, emptyList(), emptyList(), emptyList())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val mutableDeleted = MutableStateFlow(false)
    val deleted = mutableDeleted.asStateFlow()

    /** From now on the name and days are the user's and no longer follow the documents. */
    fun change(name: String, start: Long, end: Long) = run { dao.changeTrip(id, name.trim(), minOf(start, end), maxOf(start, end), isEdited = true) }

    fun take(image: Long) = run { dao.decideItem(id, image, isRemoved = false) }

    fun remove(image: Long) = run { dao.decideItem(id, image, isRemoved = true) }

    fun delete() = run {
        dao.deleteTrip(id)
        mutableDeleted.value = true
    }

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
}

@Composable
fun TripRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: TripViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val current = state
    val trip = current?.trip
    LaunchedEffect(deleted, current != null && trip == null) { if (deleted || (current != null && trip == null)) onBack() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(trip?.name.orEmpty(), onBack) {
            if (trip != null) {
                MoreMenu(
                    stringResource(R.string.trip_edit) to { editing = true }, stringResource(R.string.trip_add_item) to { adding = true },
                    stringResource(R.string.trip_delete) to { deleting = true },
                )
            }
        }
        if (trip == null) return@Column
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp)) {
            Text(trip.days(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SectionTitle(stringResource(R.string.trip_plan))
            current.steps.groupBy { it.document?.day }.forEach { (day, steps) ->
                Text(
                    day?.let { LocalDate.ofEpochDay(it).shown() } ?: stringResource(R.string.finance_undated),
                    Modifier.padding(top = 8.dp, bottom = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { steps.forEach { Step(it, onOpen) { viewModel.remove(it.image.id) } } }
            }
            if (current.photos.isNotEmpty()) {
                SectionTitle(stringResource(R.string.trip_photos), Modifier.padding(top = 8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(current.photos, key = { it.id }) { ScreenshotThumbnail(it, onOpen, Modifier.size(96.dp, 128.dp)) }
                }
            }
        }
    }
    if (trip == null) return
    if (editing) TripEditor(trip, { editing = false }) { name, start, end -> editing = false; viewModel.change(name, start, end) }
    if (adding) Others(current.others, { adding = false }) { adding = false; viewModel.take(it) }
    if (deleting) {
        ConfirmDialog(stringResource(R.string.trip_delete), stringResource(R.string.trip_delete_text), stringResource(R.string.delete), { deleting = false }, viewModel::delete)
    }
}

@Composable
private fun Step(step: TripStep, onOpen: (Long) -> Unit, onRemove: () -> Unit) {
    val document = step.document
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.clickable { onOpen(step.image.id) }.padding(start = 16.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Icon(painterResource(document?.documentType?.travelIcon ?: R.drawable.ic_receipt), null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title(document), style = MaterialTheme.typography.titleSmall)
                val lines = listOfNotNull(
                    document?.minute?.let(::shownTime), document?.merchant.takeIf { document?.place != null },
                    document?.endDay?.let { stringResource(R.string.trip_leaves, LocalDate.ofEpochDay(it).shown()) }, document?.reference,
                )
                if (lines.isNotEmpty()) Text(lines.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val context = LocalContext.current
            val event = document?.let { calendarEvent(it, title(it)) }
            val menu = listOfNotNull(
                event?.let { stringResource(R.string.calendar_add) to { addToCalendar(context, it) } }, stringResource(R.string.trip_remove_item) to onRemove,
            )
            MoreMenu(*menu.toTypedArray())
        }
    }
}

@Composable
private fun title(document: DocumentEntity?): String =
    document?.place ?: document?.merchant ?: stringResource(document?.documentType?.label ?: R.string.doc_none)

@Composable
private fun TripEditor(trip: TripEntity, onDismiss: () -> Unit, onSave: (String, Long, Long) -> Unit) {
    var name by rememberSaveable { mutableStateOf(trip.name) }
    var start by rememberSaveable { mutableStateOf(trip.startDay) }
    var end by rememberSaveable { mutableStateOf(trip.endDay) }
    EditDialog(stringResource(R.string.trip_edit), onDismiss, { onSave(name, start, end) }, name.isNotBlank()) {
        TextFieldRow(stringResource(R.string.smart_name), name, { name = it }, maxLength = 60)
        DayField(stringResource(R.string.smart_from), LocalDate.ofEpochDay(start), { start = it.toEpochDay() })
        DayField(stringResource(R.string.smart_to), LocalDate.ofEpochDay(end), { end = it.toEpochDay() })
    }
}

/** Travel documents that are not in this trip. */
@Composable
private fun Others(others: List<TripStep>, onDismiss: () -> Unit, onTake: (Long) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.trip_add_item)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (others.isEmpty()) Text(stringResource(R.string.trip_no_more))
                others.forEach { step ->
                    GroupRow(
                        title(step.document), Modifier.clickable { onTake(step.image.id) }, step.document?.documentType?.travelIcon,
                        step.document?.day?.let { LocalDate.ofEpochDay(it).shown() },
                    )
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
