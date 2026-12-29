package com.baris.screenshotvault.feature.finance

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.LifeDao
import com.baris.screenshotvault.core.designsystem.Loading
import com.baris.screenshotvault.core.designsystem.Bar
import com.baris.screenshotvault.core.designsystem.BarList
import com.baris.screenshotvault.core.designsystem.ChoiceChip
import com.baris.screenshotvault.core.designsystem.ColumnChart
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.designsystem.shown
import com.baris.screenshotvault.core.designsystem.shownMoney
import com.baris.screenshotvault.core.insight.Finance
import com.baris.screenshotvault.core.insight.FinanceReport
import com.baris.screenshotvault.core.insight.CurrencyReport
import com.baris.screenshotvault.core.insight.Period
import com.baris.screenshotvault.core.premium.PremiumFeature
import com.baris.screenshotvault.feature.detail.documentType
import com.baris.screenshotvault.feature.premium.premiumGate
import com.baris.screenshotvault.feature.share.ShareStatus
import com.baris.screenshotvault.feature.share.ShareViewModel
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.baris.screenshotvault.feature.search.label
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** [month] is any month of the year when [wholeYear]. [paid] are bills a payment was found for. */
data class FinanceState(
    val month: YearMonth,
    val wholeYear: Boolean,
    val report: FinanceReport,
    val undated: List<DocumentEntity>,
    val paid: Set<Long>,
)

@HiltViewModel
class FinanceViewModel @Inject constructor(private val saved: SavedStateHandle, dao: LifeDao) : ViewModel() {
    private val month = saved.getStateFlow("month", YearMonth.now().toString())
    private val wholeYear = saved.getStateFlow("wholeYear", false)

    val state: StateFlow<FinanceState?> = combine(
        dao.observeDocuments(Finance.types.map { it.name }), dao.observePayments(), month, wholeYear,
    ) { documents, payments, month, wholeYear ->
        val chosen = YearMonth.parse(month)
        FinanceState(
            chosen, wholeYear, Finance.report(documents, if (wholeYear) Period.year(chosen.year) else Period.month(chosen)), Finance.undated(documents),
            payments.flatMap { listOf(it.firstId, it.secondId) }.toSet(),
        )
    }
        .flowOn(Dispatchers.Default)
        .catch { emit(FinanceState(YearMonth.now(), false, FinanceReport(emptyList(), emptyList(), emptyList()), emptyList(), emptySet())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun showYear(value: Boolean) { saved["wholeYear"] = value }

    fun move(steps: Long) { saved["month"] = YearMonth.parse(month.value).let { if (wholeYear.value) it.plusYears(steps) else it.plusMonths(steps) }.toString() }
}

@Composable
fun FinanceRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: FinanceViewModel = hiltViewModel(), sharing: ShareViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var reporting by rememberSaveable { mutableStateOf(false) }
    val gate = premiumGate(PremiumFeature.REPORT)
    ShareStatus(sharing)
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.finance_title), onBack) {
            if (state?.report?.documents?.isNotEmpty() == true) TextButton({ gate { reporting = true } }) { Text(stringResource(R.string.report_make)) }
        }
        val current = state ?: return@Column Loading()
        Row(Modifier.padding(horizontal = ScreenEdge), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            ChoiceChip(!current.wholeYear, { viewModel.showYear(false) }, stringResource(R.string.finance_month))
            ChoiceChip(current.wholeYear, { viewModel.showYear(true) }, stringResource(R.string.finance_year))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ viewModel.move(-1) }) { Icon(painterResource(R.drawable.ic_backward), stringResource(R.string.finance_earlier)) }
            val locale = LocalConfiguration.current.locales[0]
            val period = if (current.wholeYear) "${current.month.year}"
            else current.month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) }
            if (reporting) ReportChoice(current, period, sharing) { reporting = false }
            Text(
                period,
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
            )
            IconButton({ viewModel.move(1) }) { Icon(painterResource(R.drawable.ic_chevron), stringResource(R.string.finance_later)) }
        }
        val report = current.report
        if (report.documents.isEmpty() && report.withoutAmount.isEmpty() && current.undated.isEmpty()) {
            return@Column EmptyState(R.drawable.ic_finance, stringResource(R.string.finance_empty))
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = ScreenEdge)) {
            if (report.currencies.isEmpty()) item { Text(stringResource(R.string.finance_empty), Modifier.padding(vertical = 16.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
            items(report.currencies, key = { "total ${it.currency}" }) { Total(it) }
            documents(R.string.finance_documents, report.documents, current.paid, onOpen)
            documents(R.string.finance_without_amount, report.withoutAmount, current.paid, onOpen)
            documents(R.string.finance_undated, current.undated, current.paid, onOpen)
            item { Column(Modifier.padding(bottom = 24.dp)) {} }
        }
    }
}

@Composable
private fun Total(report: CurrencyReport) {
    Surface(Modifier.fillMaxWidth().padding(bottom = 8.dp), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp)) {
            Column {
                Text(shownMoney(report.total, report.currency), style = MaterialTheme.typography.headlineMedium)
                if (report.tax > 0) {
                    Text(
                        stringResource(R.string.finance_tax, shownMoney(report.tax, report.currency)),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (report.byMonth.isNotEmpty()) {
                val locale = LocalConfiguration.current.locales[0]
                val most = report.byMonth.max().coerceAtLeast(1)
                Text(stringResource(R.string.finance_by_month), style = MaterialTheme.typography.titleSmall)
                ColumnChart(
                    report.byMonth.mapIndexed { index, amount ->
                        Bar(java.time.Month.of(index + 1).getDisplayName(TextStyle.NARROW_STANDALONE, locale), shownMoney(amount, report.currency), amount.toFloat() / most)
                    },
                )
            }
            val most = report.byCategory.first().second.coerceAtLeast(1)
            Text(stringResource(R.string.finance_by_category), style = MaterialTheme.typography.titleSmall)
            BarList(report.byCategory.map { (spending, amount) -> Bar(stringResource(spending.label), shownMoney(amount, report.currency), amount.toFloat() / most) })
        }
    }
}

private fun LazyListScope.documents(title: Int, documents: List<DocumentEntity>, paid: Set<Long>, onOpen: (Long) -> Unit) {
    if (documents.isEmpty()) return
    item(key = "title $title") { SectionTitle(stringResource(title)) }
    items(documents, key = { "$title ${it.screenshotId}" }) { document ->
        val name = document.merchant ?: document.documentType.label?.let { stringResource(it) }.orEmpty()
        val lines = listOfNotNull(
            document.day?.let { LocalDate.ofEpochDay(it).shown() }, stringResource(Finance.spending(document).label),
            if (document.screenshotId in paid) stringResource(R.string.finance_paid) else null,
        )
        GroupRow(name, Modifier.clickable { onOpen(document.screenshotId) }, text = lines.joinToString(" · ")) {
            document.totalMinor?.let { Text(shownMoney(it, document.currency), style = MaterialTheme.typography.titleSmall) }
        }
    }
}
