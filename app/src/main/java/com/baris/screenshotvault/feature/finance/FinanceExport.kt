package com.baris.screenshotvault.feature.finance

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.shownMoney
import com.baris.screenshotvault.core.export.Csv
import com.baris.screenshotvault.core.insight.Finance
import com.baris.screenshotvault.data.export.ReportTable
import com.baris.screenshotvault.feature.detail.documentType
import com.baris.screenshotvault.feature.search.label
import com.baris.screenshotvault.feature.share.ShareViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The documents of the period on screen as a file: a table for a spreadsheet, or a PDF with the receipts behind it. */
@Composable
fun ReportChoice(state: FinanceState, period: String, sharing: ShareViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val title = stringResource(R.string.report_title)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                GroupRow(
                    stringResource(R.string.report_pdf),
                    Modifier.clickable { onDismiss(); sharing.report(state.table(context, title, period), state.sorted().map { it.screenshotId }, "$title $period") },
                    R.drawable.ic_receipt, stringResource(R.string.report_pdf_text),
                )
                GroupRow(
                    stringResource(R.string.report_csv), Modifier.clickable { onDismiss(); sharing.table(state.csv(context), "$title $period") },
                    R.drawable.ic_list, stringResource(R.string.report_csv_text),
                )
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun FinanceState.sorted(): List<DocumentEntity> = report.documents.sortedBy { it.day ?: Long.MAX_VALUE }

private fun Context.merchant(document: DocumentEntity) = document.merchant ?: document.documentType.label?.let(::getString).orEmpty()

private fun FinanceState.table(context: Context, title: String, period: String): ReportTable {
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
    return ReportTable(
        title, period, report.currencies.map { shownMoney(it.total, it.currency) },
        listOf(R.string.field_date, R.string.field_merchant, R.string.field_spending, R.string.field_tax, R.string.field_total).map(context::getString),
        sorted().map { document ->
            listOf(
                document.day?.let { LocalDate.ofEpochDay(it).format(date) }.orEmpty(), context.merchant(document), context.getString(Finance.spending(document).label),
                document.taxMinor?.let { shownMoney(it, document.currency) }.orEmpty(), document.totalMinor?.let { shownMoney(it, document.currency) }.orEmpty(),
            )
        },
    )
}

private fun FinanceState.csv(context: Context): String {
    val csv = Csv(context.resources.configuration.locales[0])
    csv.row(
        *listOf(R.string.field_date, R.string.field_merchant, R.string.field_spending, R.string.field_reference, R.string.field_tax, R.string.field_total, R.string.field_currency)
            .map(context::getString).toTypedArray(),
    )
    sorted().forEach { document ->
        csv.row(
            // The one form of a date that every spreadsheet takes for one.
            document.day?.let { LocalDate.ofEpochDay(it).toString() }, context.merchant(document), context.getString(Finance.spending(document).label),
            document.reference, document.taxMinor?.let(csv::money), document.totalMinor?.let(csv::money), document.currency,
        )
    }
    return csv.toString()
}
