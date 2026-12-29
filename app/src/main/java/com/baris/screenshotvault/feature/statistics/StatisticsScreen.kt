package com.baris.screenshotvault.feature.statistics

import com.baris.screenshotvault.data.analysis.AnalysisControl
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.category.VisualMapper
import com.baris.screenshotvault.core.database.InsightDao
import com.baris.screenshotvault.core.database.LifeDao
import com.baris.screenshotvault.core.database.NameCount
import com.baris.screenshotvault.core.database.OcrCounts
import com.baris.screenshotvault.core.database.OrganizerDao
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.database.TagCount
import com.baris.screenshotvault.core.database.VisualCounts
import com.baris.screenshotvault.core.designsystem.Bar
import com.baris.screenshotvault.core.designsystem.BarList
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.ColumnChart
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.designsystem.shownMoney
import com.baris.screenshotvault.core.insight.DocumentReader
import com.baris.screenshotvault.core.insight.Finance
import com.baris.screenshotvault.core.insight.Period
import com.baris.screenshotvault.data.vision.StorageAnalyzer
import com.baris.screenshotvault.data.vision.StorageReport
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.category.label
import com.baris.screenshotvault.feature.collections.Tool
import com.baris.screenshotvault.feature.tags.label
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.NumberFormat
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform

/** How far each kind of analysis has come. */
data class Progress(val texts: OcrCounts, val pictures: VisualCounts, val unreadDocuments: Int, val uncompared: Int) {
    /** Images nothing is left to do for, as far as the two slow steps go. */
    val finished: Int get() = minOf(texts.completed + texts.failed, pictures.done + pictures.failed)
}

/** Images by the month they are from, for the years there are any. */
class Months(rows: List<NameCount>) {
    private val counts = rows.mapNotNull { row -> runCatching { YearMonth.parse(row.name) }.getOrNull()?.let { it to row.images } }.toMap()
    val years: List<Pair<Int, Int>> = counts.entries.groupBy({ it.key.year }, { it.value }).map { it.key to it.value.sum() }.sortedByDescending { it.first }

    fun of(year: Int): List<Int> = (1..12).map { counts[YearMonth.of(year, it)] ?: 0 }
}

data class Shares(val categories: Map<CatalogCategory, Int>, val tags: List<TagCount>, val months: Months)

/** Money by currency, for this month and this year, and how many trips there are and lie ahead. */
data class Life(val month: List<Pair<String?, Long>>, val year: List<Pair<String?, Long>>, val trips: Int, val coming: Int, val tripImages: Int)

/** [storage] is null while images are still being compared for the first time. */
data class Statistics(val progress: Progress, val shares: Shares, val life: Life, val storage: StorageReport?)

@HiltViewModel
class StatisticsViewModel @Inject constructor(
    screenshots: ScreenshotDao,
    repository: ScreenshotRepository,
    insights: InsightDao,
    organizer: OrganizerDao,
    life: LifeDao,
    storage: StorageAnalyzer,
    private val control: AnalysisControl,
) : ViewModel() {
    val choices = control.choices

    fun resume() = control.resume()

    private val progress = combine(
        screenshots.observeOcrCounts(), screenshots.observeVisualCounts(VisualMapper.VERSION), insights.observeUnreadCount(DocumentReader.VERSION),
        insights.observeUnprintedCount(com.baris.screenshotvault.core.vision.Prints.VERSION), ::Progress,
    )

    private val shares = combine(repository.observeCategoryCounts(), organizer.observeTags(), insights.observeMonths()) { categories, tags, months ->
        Shares(categories, tags.filter { it.images > 0 }.take(TOP), Months(months))
    }

    private val lifeSummary = combine(life.observeDocuments(Finance.types.map { it.name }), life.observeTrips(), life.observeTripItems()) { documents, trips, items ->
        val today = LocalDate.now()
        fun spent(period: Period) = Finance.report(documents, period).currencies.map { it.currency to it.total }
        Life(
            spent(Period.month(YearMonth.from(today))), spent(Period.year(today.year)), trips.size, trips.count { it.endDay >= today.toEpochDay() },
            items.map { it.screenshotId }.distinct().size,
        )
    }

    /** Null until the database has answered. While analysis runs, the numbers are brought up to date once a second. */
    val state: StateFlow<Statistics?> = combine(progress, shares, lifeSummary, storage.report, ::Statistics)
        .transform {
            emit(it)
            delay(REFRESH_MS)
        }
        .flowOn(Dispatchers.Default)
        .catch { emit(EMPTY) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private companion object {
        const val TOP = 8
        const val REFRESH_MS = 1_000L
        val EMPTY = Statistics(Progress(OcrCounts(0, 0, 0), VisualCounts(0, 0, 0), 0, 0), Shares(emptyMap(), emptyList(), Months(emptyList())), Life(emptyList(), emptyList(), 0, 0, 0), null)
    }
}

@Composable
fun StatisticsRoute(onBack: () -> Unit, onTool: (Tool) -> Unit, onTags: () -> Unit, viewModel: StatisticsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val choices by viewModel.choices.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.statistics_title), onBack)
        val current = state ?: return@Column Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        if (current.progress.texts.total == 0) return@Column EmptyState(R.drawable.ic_chart, stringResource(R.string.statistics_empty))
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp),
            Arrangement.spacedBy(8.dp),
        ) {
            Totals(current)
            Analysis(current.progress, choices.paused, viewModel::resume)
            Archive(current.shares.months)
            Distribution(current, onTags)
            Copies(current.storage) { onTool(Tool.STORAGE) }
            Money(current.life) { onTool(Tool.FINANCE) }
            Travel(current.life) { onTool(Tool.TRIPS) }
        }
    }
}

@Composable
private fun shown(number: Int): String = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(number)

@Composable
private fun Totals(state: Statistics) {
    val context = LocalContext.current
    val total = state.progress.texts.total
    Column(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
            Figure(shown(total), stringResource(R.string.home_total), Modifier.weight(1f))
            Figure(shown(state.progress.finished), stringResource(R.string.statistics_analysed), Modifier.weight(1f))
        }
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
            Figure(shown(total - state.progress.finished), stringResource(R.string.statistics_waiting), Modifier.weight(1f))
            Figure(state.storage?.let { Formatter.formatFileSize(context, it.bytes) } ?: "…", stringResource(R.string.statistics_space), Modifier.weight(1f))
        }
    }
}

@Composable
private fun Figure(value: String, label: String, modifier: Modifier) {
    Surface(modifier.fillMaxHeight().semantics(mergeDescendants = true) {}, MaterialTheme.shapes.medium, MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall)
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A surface for a chart. */
@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp)) { content() }
    }
}

@Composable
private fun Analysis(progress: Progress, paused: Boolean, onResume: () -> Unit) {
    val total = progress.texts.total
    @Composable
    fun bar(name: Int, done: Int, failed: Int): Bar {
        val value = stringResource(R.string.statistics_of, shown(done), shown(total))
        return Bar(stringResource(name), if (failed == 0) value else value + " · " + stringResource(R.string.statistics_failed, shown(failed)), done.toFloat() / total)
    }
    SectionTitle(
        stringResource(if (paused) R.string.analysis_paused else R.string.statistics_analysis),
        action = if (paused) stringResource(R.string.analysis_resume) else null, onAction = onResume,
    )
    if (progress.texts.completed + progress.texts.failed < total) {
        Text(
            stringResource(R.string.statistics_after_text),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Card {
        BarList(
            listOf(
                bar(R.string.statistics_text, progress.texts.completed, progress.texts.failed),
                bar(R.string.statistics_picture, progress.pictures.done, progress.pictures.failed),
                bar(R.string.statistics_documents, (progress.texts.completed - progress.unreadDocuments).coerceAtLeast(0), 0),
                bar(R.string.statistics_compared, (total - progress.uncompared).coerceAtLeast(0), 0),
            ),
        )
    }
}

@Composable
private fun Archive(months: Months) {
    if (months.years.isEmpty()) return
    // The years with images, the latest first; one without any is not worth a stop.
    var index by rememberSaveable { mutableStateOf(0) }
    val (year, images) = months.years[index.coerceIn(months.years.indices)]
    val counts = months.of(year)
    val most = counts.max().coerceAtLeast(1)
    val locale = LocalConfiguration.current.locales[0]
    SectionTitle(stringResource(R.string.statistics_archive))
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ index++ }, enabled = index < months.years.lastIndex) { Icon(painterResource(R.drawable.ic_backward), stringResource(R.string.finance_earlier)) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$year", style = MaterialTheme.typography.titleMedium)
                Text(
                    pluralStringResource(R.plurals.images_count, images, images), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
            IconButton({ index-- }, enabled = index > 0) { Icon(painterResource(R.drawable.ic_chevron), stringResource(R.string.finance_later)) }
        }
        ColumnChart(
            counts.mapIndexed { month, count ->
                Bar(Month.of(month + 1).getDisplayName(TextStyle.NARROW_STANDALONE, locale), pluralStringResource(R.plurals.images_count, count, count), count.toFloat() / most)
            },
        )
        if (months.years.size > 1) {
            val largest = months.years.maxOf { it.second }
            BarList(months.years.take(6).map { (year, count) -> Bar("$year", shown(count), count.toFloat() / largest) })
        }
    }
}

@Composable
private fun Distribution(state: Statistics, onTags: () -> Unit) {
    val total = state.progress.texts.total
    val categories = state.shares.categories.filterValues { it > 0 }.toList().sortedByDescending { it.second }
    SectionTitle(stringResource(R.string.categories))
    Card {
        val without = total - categories.sumOf { it.second }
        val rows = categories.map { (category, count) -> stringResource(category.label) to count } +
            if (without > 0) listOf(stringResource(R.string.statistics_uncategorised) to without) else emptyList()
        val most = rows.maxOf { it.second }.coerceAtLeast(1)
        BarList(rows.map { (name, count) -> Bar(name, shown(count), count.toFloat() / most) })
    }
    val tags = state.shares.tags
    if (tags.isEmpty()) return
    SectionTitle(stringResource(R.string.tags_screen), action = stringResource(R.string.see_all), onAction = onTags)
    Card {
        val most = tags.maxOf { it.images }
        BarList(tags.map { Bar(it.label(), shown(it.images), it.images.toFloat() / most) })
    }
}

@Composable
private fun Copies(report: StorageReport?, onClick: () -> Unit) {
    val context = LocalContext.current
    SectionTitle(stringResource(R.string.statistics_copies))
    if (report == null) return Text(stringResource(R.string.statistics_comparing), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Group {
        val copies = report.copies.sumOf { it.images.size - 1 }
        GroupRow(
            stringResource(R.string.cleanup_copies), Modifier.clickable(onClick = onClick), R.drawable.ic_copies,
            pluralStringResource(R.plurals.cleanup_selected, copies, copies, Formatter.formatFileSize(context, report.frees(report.copies.flatMap { it.images.drop(1) }))),
        ) { Chevron() }
        val similar = report.similar.sumOf { it.images.size }
        GroupRow(
            stringResource(R.string.cleanup_similar), Modifier.clickable(onClick = onClick), R.drawable.ic_similar,
            pluralStringResource(R.plurals.images_count, similar, similar),
        ) { Chevron() }
    }
}

@Composable
private fun Money(life: Life, onClick: () -> Unit) {
    if (life.year.isEmpty()) return
    fun sum(amounts: List<Pair<String?, Long>>) = amounts.joinToString(" · ") { (currency, total) -> shownMoney(total, currency) }.ifEmpty { "–" }
    SectionTitle(stringResource(R.string.finance_title))
    Group {
        GroupRow(stringResource(R.string.home_spent), Modifier.clickable(onClick = onClick), R.drawable.ic_calendar, sum(life.month)) { Chevron() }
        GroupRow(stringResource(R.string.finance_spent_year), Modifier.clickable(onClick = onClick), R.drawable.ic_finance, sum(life.year)) { Chevron() }
    }
}

@Composable
private fun Travel(life: Life, onClick: () -> Unit) {
    if (life.trips == 0) return
    SectionTitle(stringResource(R.string.trips_title))
    Group {
        GroupRow(
            pluralStringResource(R.plurals.statistics_trips, life.trips, life.trips), Modifier.clickable(onClick = onClick), R.drawable.ic_trip,
            listOfNotNull(
                if (life.coming > 0) stringResource(R.string.trips_coming) + ": " + shown(life.coming) else null,
                pluralStringResource(R.plurals.images_count, life.tripImages, life.tripImages),
            ).joinToString(" · "),
        ) { Chevron() }
    }
}
