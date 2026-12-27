package com.baris.screenshotvault.feature.detail

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.Icon
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.designsystem.ChoiceField
import com.baris.screenshotvault.core.designsystem.DayField
import com.baris.screenshotvault.core.designsystem.EditDialog
import com.baris.screenshotvault.core.designsystem.FactRow
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.MoneyField
import com.baris.screenshotvault.core.designsystem.TextFieldRow
import com.baris.screenshotvault.core.designsystem.moneyInput
import com.baris.screenshotvault.core.designsystem.shown
import com.baris.screenshotvault.core.designsystem.shownMoney
import com.baris.screenshotvault.core.insight.DocumentReader
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.MoneyReader
import com.baris.screenshotvault.core.insight.Spending
import com.baris.screenshotvault.feature.search.label
import java.time.LocalDate

val DocumentEntity.documentType: DocumentType
    get() = DocumentType.entries.firstOrNull { it.name == type } ?: DocumentType.NONE

fun shownTime(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

/** What the text says as a document. Only what was read or what the user set is shown. */
@Composable
internal fun DocumentSection(document: DocumentEntity, onSave: (DocumentEntity) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val type = document.documentType
    Group {
        GroupRow(
            stringResource(type.label ?: R.string.doc_none), Modifier.clickable { editing = true }, icon = R.drawable.ic_receipt,
            text = if (document.isEdited) stringResource(R.string.doc_edited) else null,
        ) { Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.doc_edit)) }
        document.merchant?.let { FactRow(stringResource(R.string.field_merchant), it) }
        document.place?.let { FactRow(stringResource(R.string.field_place), it) }
        document.day?.let { day ->
            FactRow(stringResource(R.string.field_date), listOfNotNull(LocalDate.ofEpochDay(day).shown(), document.minute?.let(::shownTime)).joinToString(" "))
        }
        document.endDay?.let { FactRow(stringResource(R.string.field_end_date), LocalDate.ofEpochDay(it).shown()) }
        document.totalMinor?.let { FactRow(stringResource(R.string.field_total), shownMoney(it, document.currency)) }
        document.taxMinor?.let { FactRow(stringResource(R.string.field_tax), shownMoney(it, document.currency)) }
        if (type.spending) {
            Spending.entries.firstOrNull { it.name == document.spending }?.let { FactRow(stringResource(R.string.field_spending), stringResource(it.label)) }
        }
        document.reference?.let { FactRow(stringResource(R.string.field_reference), it) }
        val items = DocumentReader.readItems(document.items)
        if (items.isNotEmpty()) {
            FactRow(
                stringResource(R.string.field_items),
                items.joinToString("\n") { item -> item.minor?.let { "${item.name}  ${shownMoney(it, document.currency)}" } ?: item.name },
            )
        }
    }
    if (editing) DocumentEditor(document, onDismiss = { editing = false }) { editing = false; onSave(it) }
}

@Composable
private fun DocumentEditor(document: DocumentEntity, onDismiss: () -> Unit, onSave: (DocumentEntity) -> Unit) {
    var type by remember { mutableStateOf(document.documentType) }
    var merchant by rememberSaveable { mutableStateOf(document.merchant.orEmpty()) }
    var place by rememberSaveable { mutableStateOf(document.place.orEmpty()) }
    var reference by rememberSaveable { mutableStateOf(document.reference.orEmpty()) }
    var day by rememberSaveable { mutableStateOf(document.day) }
    var endDay by rememberSaveable { mutableStateOf(document.endDay) }
    var amount by rememberSaveable { mutableStateOf(moneyInput(document.totalMinor)) }
    var currency by rememberSaveable { mutableStateOf(document.currency ?: MoneyReader.currencies.first()) }
    var spending by remember { mutableStateOf(Spending.entries.firstOrNull { it.name == document.spending } ?: Spending.OTHER) }
    val minor = MoneyReader.parse(amount)
    EditDialog(
        stringResource(R.string.doc_edit), onDismiss, canSave = amount.isBlank() || minor != null,
        onSave = {
            onSave(
                document.copy(
                    type = type.name, confidence = 1f, isEdited = true,
                    merchant = merchant.trim().ifEmpty { null }, place = place.trim().ifEmpty { null }, reference = reference.trim().ifEmpty { null },
                    day = day, minute = document.minute.takeIf { day == document.day }, endDay = endDay,
                    totalMinor = minor, currency = if (minor != null) currency else document.currency,
                    spending = if (type.spending) spending.name else null,
                ),
            )
        },
    ) {
        ChoiceField(stringResource(R.string.doc_kind), type, DocumentType.entries, { stringResource(it.label ?: R.string.doc_none) }) { type = it }
        TextFieldRow(stringResource(R.string.field_merchant), merchant, { merchant = it })
        if (type.travel || place.isNotEmpty()) TextFieldRow(stringResource(R.string.field_place), place, { place = it })
        DayField(stringResource(R.string.field_date), day?.let(LocalDate::ofEpochDay), { day = it.toEpochDay() }) { day = null }
        DayField(stringResource(R.string.field_end_date), endDay?.let(LocalDate::ofEpochDay), { endDay = it.toEpochDay() }) { endDay = null }
        MoneyField(stringResource(R.string.field_total), amount, currency, { amount = it }, { currency = it })
        if (type.spending) ChoiceField(stringResource(R.string.field_spending), spending, Spending.entries, { stringResource(it.label) }) { spending = it }
        TextFieldRow(stringResource(R.string.field_reference), reference, { reference = it })
    }
}
