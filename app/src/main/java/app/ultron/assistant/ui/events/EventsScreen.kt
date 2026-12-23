package app.ultron.assistant.ui.events

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.look.EventProblem
import app.ultron.assistant.core.look.EventReader
import app.ultron.assistant.core.look.FoundEvent
import app.ultron.assistant.core.look.PictureEvents
import app.ultron.assistant.core.look.PictureReader
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class EventsViewModel @Inject constructor(private val events: PictureEvents, private val reader: PictureReader, private val device: DeviceState, private val settings: SettingsStore, private val calendar: app.ultron.assistant.core.calendar.Clashes? = null) : ViewModel() {
    suspend fun clash(one: FoundEvent): LocalizedText? = one.start?.takeIf { one.from != null && one.keep }?.let { calendar?.at(it, one.minutes.toLong()) }?.takeIf { it.isNotEmpty() }?.let { app.ultron.assistant.core.calendar.Clashes.said(it) }

    val found = events.found
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<LocalizedText?>(null)

    fun pick(uri: Uri) = viewModelScope.launch {
        if (!settings.current().pictureEvents) { message.value = LocalizedText("קודם מפעילים את זה בהגדרות > תוספות חכמות.", "First turn this on in Settings > Smart extras."); return@launch }
        busy.value = true
        try {
            val problem = reader.load(uri)?.let { events.fromPicture(it) } ?: EventProblem.NOTHING.takeIf { events.found.value.isEmpty() }
            message.value = problem?.let { LocalizedText(it.hebrew, it.english) }
        } finally { busy.value = false }
    }
    fun change(at: Int, to: FoundEvent) { found.value = found.value.toMutableList().also { if (at in it.indices) it[at] = to } }
    fun add() = viewModelScope.launch {
        if (!device.isGranted(AppPermission.CALENDAR)) { message.value = LocalizedText("צריך הרשאה ליומן: הגדרות > הרשאות.", "This needs the calendar permission: Settings > Permissions."); return@launch }
        val count = events.add()
        message.value = if (count == 0) LocalizedText("היומן לא קיבל את האירועים.", "The calendar did not accept the events.") else LocalizedText("נוספו ליומן: $count.", "Added to the calendar: $count.")
    }
}

private val DAY = DateTimeFormatter.ofPattern("d/M/yyyy", Locale.ROOT)
private val HOUR = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

@Composable
fun EventsScreen(onBack: () -> Unit, viewModel: EventsViewModel = hiltViewModel()) {
    val found by viewModel.found.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(viewModel::pick) }
    Page(R.string.events_title, onBack) {
        Hint(stringResource(R.string.events_how))
        BigButton(R.string.qr_pick, enabled = !busy) { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let { Text(it.inLanguage(screenLanguage()), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary) }
        found.forEachIndexed { i, one -> EventCard(one, viewModel::clash) { viewModel.change(i, it) } }
        if (found.isNotEmpty()) BigButton(R.string.events_add, enabled = !busy && found.any { it.keep } && found.all { !it.keep || it.ready }) { viewModel.add() }
    }
}

@Composable
private fun EventCard(one: FoundEvent, clash: suspend (FoundEvent) -> LocalizedText?, change: (FoundEvent) -> Unit) = Panel {
    // What is typed stays as it is, also while it is not a day yet.
    var day by remember { mutableStateOf(one.day?.format(DAY).orEmpty()) }
    var hours by remember { mutableStateOf(listOfNotNull(one.from, one.to).joinToString(" - ") { it.format(HOUR) }) }
    val style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
    val busy by androidx.compose.runtime.produceState<LocalizedText?>(null, one) { value = clash(one) }
    busy?.let { Text(it.inLanguage(screenLanguage()), color = MaterialTheme.colorScheme.error) }
    SwitchRow(R.string.events_keep, null, one.keep) { change(one.copy(keep = it)) }
    OutlinedTextField(one.title, { change(one.copy(title = it)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.events_name)) }, isError = one.title.isBlank(), textStyle = style)
    OutlinedTextField(day, { day = it; change(one.copy(day = EventReader.day(it, LocalDate.now()))) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.events_day)) }, isError = one.day == null, singleLine = true, textStyle = style)
    OutlinedTextField(
        hours, { hours = it; val read = EventReader.hours(it); change(one.copy(from = read?.first, to = read?.second)) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.events_hours)) }, isError = hours.isNotBlank() && one.from == null, singleLine = true, textStyle = style,
    )
    OutlinedTextField(one.place, { change(one.copy(place = it)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.events_place)) }, textStyle = style)
}
