@file:OptIn(ExperimentalMaterial3Api::class)

package app.ultron.assistant.ui.lists

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.ultron.assistant.R
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.TextStyle

@Composable
private fun Form(title: Int, confirm: Int, enabled: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit, content: @Composable () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(title)) },
    text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() } },
    confirmButton = { TextButton(onConfirm, enabled = enabled) { Text(stringResource(confirm)) } },
    dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
)

@Composable
private fun Field(text: String, label: Int, number: Boolean = false, error: Int? = null, onChange: (String) -> Unit) = OutlinedTextField(
    text, onChange, Modifier.fillMaxWidth(), label = { Text(stringResource(label)) }, singleLine = true,
    isError = error != null, supportingText = error?.let { { Text(stringResource(it)) } },
    keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text),
)

@Composable
internal fun NameDialog(onDismiss: () -> Unit, create: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    Form(R.string.lists_new, R.string.save, name.isNotBlank(), onDismiss, { create(name.trim()); onDismiss() }) {
        Field(name, R.string.lists_name) { name = it }
    }
}

@Composable
internal fun TimerDialog(onDismiss: () -> Unit, start: (Double, String) -> Unit) {
    var minutes by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    val length = minutes.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it <= 10_080 }
    Form(R.string.timer_new, R.string.timer_start, length != null, onDismiss, { start(length!!, name); onDismiss() }) {
        Field(minutes, R.string.timer_minutes, number = true) { minutes = it }
        Field(name, R.string.timer_name) { name = it }
    }
}

@Composable
internal fun AlarmDialog(onDismiss: () -> Unit, save: (Int, Int, Set<DayOfWeek>, String) -> Unit) {
    val time = rememberTimePickerState(7, 0, DateFormat.is24HourFormat(LocalContext.current))
    var days by remember { mutableStateOf(emptySet<DayOfWeek>()) }
    var name by remember { mutableStateOf("") }
    Form(R.string.alarm_new, R.string.save, true, onDismiss, { save(time.hour, time.minute, days, name); onDismiss() }) {
        TimeInput(time)
        Text(stringResource(R.string.alarm_repeat))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DayOfWeek.entries.sortedBy { it.value % 7 }.forEach { day ->
                FilterChip(day in days, { days = if (day in days) days - day else days + day }, { Text(day.getDisplayName(TextStyle.SHORT, screenLanguage().locale)) })
            }
        }
        Field(name, R.string.timer_name) { name = it }
    }
}

@Composable
internal fun ReminderDialog(onDismiss: () -> Unit, save: (LocalDateTime, String, (Boolean) -> Unit) -> Unit) {
    var text by remember { mutableStateOf("") }
    var date by remember { mutableStateOf<LocalDate?>(null) }
    var past by remember { mutableStateOf(false) }
    val soon = remember { LocalTime.now().plusHours(1) }
    val time = rememberTimePickerState(soon.hour, soon.minute, DateFormat.is24HourFormat(LocalContext.current))
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = LocalDate.now().toEpochDay() * DAY,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= LocalDate.now().toEpochDay() * DAY
        },
    )
    val chosen = date
    if (chosen == null) {
        DatePickerDialog(
            onDismiss,
            confirmButton = {
                TextButton({ date = picker.selectedDateMillis?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate() } }) {
                    Text(stringResource(R.string.next))
                }
            },
            dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(picker) }
    } else {
        Form(R.string.reminder_new, R.string.save, text.isNotBlank(), onDismiss, {
            save(chosen.atTime(time.hour, time.minute), text) { saved -> if (saved) onDismiss() else past = true }
        }) {
            Field(text, R.string.reminder_text, error = R.string.reminder_past.takeIf { past }) { text = it; past = false }
            TimeInput(time)
        }
    }
}

private const val DAY = 86_400_000L
