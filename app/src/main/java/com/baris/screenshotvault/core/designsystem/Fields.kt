package com.baris.screenshotvault.core.designsystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.insight.MoneyReader
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency

fun LocalDate.shown(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

/** An amount the way this language writes it; a plain number if the currency is not known. */
fun shownMoney(minor: Long, currency: String?): String {
    val code = currency?.let { runCatching { Currency.getInstance(it) }.getOrNull() }
    val format = if (code == null) NumberFormat.getNumberInstance() else NumberFormat.getCurrencyInstance().apply { this.currency = code }
    val cents = if (minor % 100 == 0L && (code == null || code.defaultFractionDigits == 0)) 0 else 2
    format.minimumFractionDigits = cents
    format.maximumFractionDigits = cents
    return format.format(minor / 100.0)
}

/** An amount as it is typed. */
fun moneyInput(minor: Long?): String = if (minor == null) "" else {
    val sign = DecimalFormatSymbols.getInstance().decimalSeparator
    if (minor % 100 == 0L) "${minor / 100}" else "${minor / 100}$sign${"%02d".format(minor % 100)}"
}

/** A dialog for changing a few values; it scrolls when the keyboard leaves little room. */
@Composable
fun EditDialog(
    title: String,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    canSave: Boolean = true,
    confirm: String = stringResource(R.string.save),
    content: @Composable ColumnScope.() -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        },
        confirmButton = { TextButton(onClick = onSave, enabled = canSave) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Asks before something that cannot be taken back. */
@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun TextFieldRow(label: String, value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier, maxLength: Int = 80) {
    OutlinedTextField(
        value, { if (it.length <= maxLength) onValue(it) }, modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true, shape = MaterialTheme.shapes.medium,
    )
}

/** An amount and its currency. The amount is marked while it is no number. */
@Composable
fun MoneyField(label: String, amount: String, currency: String, onAmount: (String) -> Unit, onCurrency: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            amount, { if (it.length <= 16) onAmount(it) }, Modifier.fillMaxWidth(),
            label = { Text(label) }, singleLine = true, shape = MaterialTheme.shapes.medium,
            isError = amount.isNotBlank() && MoneyReader.parse(amount) == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        ChoiceField(stringResource(R.string.field_currency), currency, MoneyReader.currencies, { it }, onCurrency)
    }
}

/** A value that is chosen, not typed. */
@Composable
internal fun ValueField(label: String, value: String, onClick: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            trailing()
        }
    }
}

@Composable
fun <T> ChoiceField(label: String, value: T, options: List<T>, name: @Composable (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ValueField(label, name(value), { open = true }) { Icon(painterResource(R.drawable.ic_expand), null, Modifier.padding(12.dp).size(24.dp)) }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(name(option)) }, onClick = { open = false; onSelect(option) })
            }
        }
    }
}

private const val DAY_MS = 86_400_000L

/** [onClear] is null when the day may not be left out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayField(label: String, day: LocalDate?, onDay: (LocalDate) -> Unit, onClear: (() -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    ValueField(label, day?.shown() ?: stringResource(R.string.field_not_set), { open = true }) {
        if (day != null && onClear != null) {
            IconButton(onClick = onClear) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.field_clear), Modifier.size(20.dp)) }
        } else {
            Icon(painterResource(R.drawable.ic_calendar), null, Modifier.padding(12.dp).size(24.dp))
        }
    }
    if (open) {
        val state = rememberDatePickerState((day ?: LocalDate.now()).toEpochDay() * DAY_MS)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    open = false
                    state.selectedDateMillis?.let { onDay(LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MS))) }
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state, Modifier.verticalScroll(rememberScrollState())) }
    }
}

/** A name and its value in one line of a [Group]. */
@Composable
fun FactRow(name: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(name, Modifier.width(120.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}
