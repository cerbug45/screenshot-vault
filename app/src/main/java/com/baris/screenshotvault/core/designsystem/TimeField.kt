package com.baris.screenshotvault.core.designsystem

import android.text.format.DateFormat
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.baris.screenshotvault.R
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

fun LocalTime.shown(): String = format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

fun LocalDateTime.shown(): String = "${toLocalDate().shown()} ${toLocalTime().shown()}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeField(label: String, time: LocalTime, onTime: (LocalTime) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ValueField(label, time.shown(), { open = true })
    if (open) {
        val state = rememberTimePickerState(time.hour, time.minute, DateFormat.is24HourFormat(LocalContext.current))
        AlertDialog(
            onDismissRequest = { open = false },
            text = { TimePicker(state, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton({ open = false; onTime(LocalTime.of(state.hour, state.minute)) }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
