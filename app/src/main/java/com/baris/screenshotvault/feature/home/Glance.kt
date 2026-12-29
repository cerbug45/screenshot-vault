package com.baris.screenshotvault.feature.home

import com.baris.screenshotvault.core.premium.PremiumFeature
import com.baris.screenshotvault.feature.premium.PremiumMark
import com.baris.screenshotvault.feature.premium.isUnlocked
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.LifeDao
import com.baris.screenshotvault.core.database.ReminderDao
import com.baris.screenshotvault.core.database.ReminderEntity
import com.baris.screenshotvault.core.database.TripEntity
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.designsystem.shown
import com.baris.screenshotvault.core.designsystem.shownMoney
import com.baris.screenshotvault.core.insight.Finance
import com.baris.screenshotvault.core.insight.Period
import com.baris.screenshotvault.feature.collections.Tool
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** What is worth knowing today: the next reminder, the next trip and what this month has cost. */
data class GlanceState(val reminder: ReminderEntity?, val trip: TripEntity?, val spent: List<Pair<String?, Long>>) {
    val isEmpty: Boolean get() = reminder == null && trip == null && spent.isEmpty()
}

@HiltViewModel
class GlanceViewModel @Inject constructor(reminders: ReminderDao, life: LifeDao) : ViewModel() {
    /** Null until the database has answered. */
    val state: StateFlow<GlanceState?> = combine(
        reminders.observeOpen(), life.observeTrips(), life.observeDocuments(Finance.types.map { it.name }),
    ) { open, trips, documents ->
        val today = LocalDate.now()
        GlanceState(
            open.firstOrNull(),
            trips.filter { it.endDay >= today.toEpochDay() && it.startDay <= today.plusDays(AHEAD).toEpochDay() }.minByOrNull { it.startDay },
            Finance.report(documents, Period.month(YearMonth.from(today))).currencies.map { it.currency to it.total },
        )
    }
        .flowOn(Dispatchers.Default)
        .catch { emit(GlanceState(null, null, emptyList())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private companion object {
        /** A trip further away than this is nothing for today. */
        const val AHEAD = 60L
    }
}

/** Takes no room at all while there is nothing to say. */
@Composable
fun Glance(onTool: (Tool) -> Unit, viewModel: GlanceViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val current = state?.takeIf { !it.isEmpty } ?: return
    SectionTitle(stringResource(R.string.home_glance), Modifier.padding(start = ScreenEdge, top = 12.dp, end = 8.dp))
    Group(Modifier.padding(horizontal = ScreenEdge)) {
        current.reminder?.let {
            val day = Instant.ofEpochMilli(it.dueAt).atZone(ZoneId.systemDefault()).toLocalDate()
            GroupRow(
                it.title, Modifier.clickable { onTool(Tool.REMINDERS) }, R.drawable.ic_bell,
                if (it.dueAt <= System.currentTimeMillis()) stringResource(R.string.reminders_overdue) + " · " + day.shown() else day.shown(),
            ) { Chevron() }
        }
        current.trip?.let {
            GroupRow(it.name, Modifier.clickable { onTool(Tool.TRIPS) }, R.drawable.ic_trip, LocalDate.ofEpochDay(it.startDay).shown()) { End(PremiumFeature.TRIPS) }
        }
        if (current.spent.isNotEmpty()) {
            GroupRow(
                stringResource(R.string.home_spent), Modifier.clickable { onTool(Tool.FINANCE) }, R.drawable.ic_finance,
                current.spent.joinToString(" · ") { (currency, total) -> shownMoney(total, currency) },
            ) { End(PremiumFeature.FINANCE) }
        }
    }
}

@Composable
private fun End(feature: PremiumFeature) = if (isUnlocked(feature)) Chevron() else PremiumMark(feature)
