package app.ultron.assistant.ui.lists

import app.ultron.assistant.core.action.LocalizedText
import app.ultron.assistant.core.schedule.skips
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.lists.ListItem
import app.ultron.assistant.core.lists.Lists
import app.ultron.assistant.core.schedule.Kind
import app.ultron.assistant.core.schedule.Scheduled
import app.ultron.assistant.core.schedule.clockText
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.Say
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.ConfirmDialog
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import java.time.LocalDate
import kotlinx.coroutines.delay

private val TIME_PARTS = listOf(
    "timers" to R.string.lists_timers, "alarms" to R.string.lists_alarms,
    "reminders" to R.string.lists_reminders, "stopwatch" to R.string.lists_stopwatch,
)

@Composable
internal fun screenLanguage() = Language.of(LocalConfiguration.current.locales[0].language) ?: Language.ENGLISH

@Composable
fun ListsScreen(openPermissions: () -> Unit, viewModel: ListsViewModel = hiltViewModel()) {
    val scheduled by viewModel.scheduled.collectAsStateWithLifecycle()
    val userLists by viewModel.userLists.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf("timers") }
    var naming by remember { mutableStateOf(false) }

    Page(R.string.tab_lists) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val parts = TIME_PARTS + listOf(Lists.SHOPPING to R.string.lists_shopping, Lists.TASKS to R.string.lists_tasks)
            parts.forEach { (id, name) -> FilterChip(open == id, { open = id }, { Text(stringResource(name)) }) }
            userLists.forEach { list -> FilterChip(open == "list/${list.name}", { open = "list/${list.name}" }, { Text(list.name) }) }
            FilterChip(false, { naming = true }, { Text(stringResource(R.string.lists_new)) }, leadingIcon = { Icon(painterResource(R.drawable.ic_add), null) })
        }
        if (TIME_PARTS.any { it.first == open } && open != "stopwatch" && viewModel.notificationsOff()) {
            Panel {
                Text(stringResource(R.string.lists_no_notifications), color = MaterialTheme.colorScheme.error)
                BigButton(R.string.open_permissions, onClick = openPermissions)
            }
        }
        when (open) {
            "timers" -> Timers(scheduled.filter { it.kind == Kind.TIMER }, viewModel)
            "alarms" -> Alarms(scheduled.filter { it.kind == Kind.ALARM }, viewModel)
            "reminders" -> Reminders(scheduled.filter { it.kind == Kind.REMINDER }, viewModel)
            "stopwatch" -> StopwatchPart(viewModel)
            else -> {
                val list = open.removePrefix("list/")
                Items(list, items.filter { it.list == list }, viewModel, canDelete = open.startsWith("list/")) { open = Lists.SHOPPING }
            }
        }
    }
    if (naming) NameDialog(onDismiss = { naming = false }) { name -> viewModel.create(name); open = "list/$name" }
}

/** The time in milliseconds, renewed often enough for a countdown. */
@Composable
private fun ticking(running: Boolean): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running) {
        while (running) {
            now = System.currentTimeMillis()
            delay(200)
        }
    }
    return now
}

@Composable
private fun Timers(timers: List<Scheduled>, viewModel: ListsViewModel) {
    var adding by remember { mutableStateOf(false) }
    val now = ticking(timers.any { it.pausedMillis == null })
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1, 5, 10, 15).forEach { minutes ->
            OutlinedButton({ viewModel.startTimer(minutes.toDouble(), "") }, Modifier.weight(1f).heightIn(min = 52.dp), contentPadding = PaddingValues(4.dp)) {
                Text("$minutes:00", maxLines = 1)
            }
        }
    }
    BigButton(R.string.timer_new) { adding = true }
    timers.forEach { timer ->
        Panel {
            if (timer.label.isNotBlank()) Text(timer.label, style = MaterialTheme.typography.titleMedium)
            Text(clockText(timer.remaining(now)), style = MaterialTheme.typography.displayMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val paused = timer.pausedMillis != null
                IconButton({ if (paused) viewModel.resume(timer) else viewModel.pause(timer) }) {
                    Icon(
                        painterResource(if (paused) R.drawable.ic_play else R.drawable.ic_pause),
                        stringResource(if (paused) R.string.timer_resume else R.string.timer_pause),
                    )
                }
                OutlinedButton({ viewModel.addMinute(timer) }) { Text(stringResource(R.string.ring_minute)) }
                IconButton({ viewModel.delete(timer) }) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete)) }
            }
        }
    }
    if (adding) TimerDialog(onDismiss = { adding = false }, start = viewModel::startTimer)
}

@Composable
private fun Alarms(alarms: List<Scheduled>, viewModel: ListsViewModel) {
    var adding by remember { mutableStateOf(false) }
    BigButton(R.string.alarm_new) { adding = true }
    if (alarms.isEmpty()) Hint(stringResource(R.string.lists_empty))
    alarms.sortedBy { it.time.toLocalTime() }.forEach { alarm ->
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(Say.time(alarm.time), style = MaterialTheme.typography.displaySmall)
                    if (alarm.label.isNotBlank()) Text(alarm.label)
                    val days = alarm.repeatDays
                    val hint = if (days.isEmpty()) Say.moment(alarm.time, LocalDate.now()) else Say.days(days)
                    if (alarm.enabled || days.isNotEmpty()) Hint(hint.inLanguage(screenLanguage()))
                    if (alarm.enabled && alarm.skips(java.time.LocalDateTime.now())) Hint(LocalizedText("מדלג. הפעם הבאה: ${Say.moment(alarm.time, LocalDate.now()).hebrew}", "Skipping. Next: ${Say.moment(alarm.time, LocalDate.now()).english}").inLanguage(screenLanguage()))
                }
                Switch(alarm.enabled, { viewModel.enable(alarm, it) })
                IconButton({ viewModel.delete(alarm) }) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete)) }
            }
        }
    }
    if (adding) AlarmDialog(onDismiss = { adding = false }, save = viewModel::addAlarm)
}

@Composable
private fun Reminders(reminders: List<Scheduled>, viewModel: ListsViewModel) {
    var adding by remember { mutableStateOf(false) }
    BigButton(R.string.reminder_new) { adding = true }
    if (reminders.isEmpty()) Hint(stringResource(R.string.lists_empty))
    reminders.forEach { reminder ->
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(reminder.label, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
                    Hint(Say.moment(reminder.time, LocalDate.now()).inLanguage(screenLanguage()))
                    if (reminder.seconds != 0L) Hint(Say.every(reminder.seconds).inLanguage(screenLanguage()))
                    if (reminder.days.isNotEmpty()) Hint(Say.days(reminder.repeatDays).inLanguage(screenLanguage()))
                }
                IconButton({ viewModel.delete(reminder) }) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete)) }
            }
        }
    }
    if (adding) ReminderDialog(onDismiss = { adding = false }, save = viewModel::addReminder)
}

@Composable
private fun StopwatchPart(viewModel: ListsViewModel) {
    val state by viewModel.stopwatch.state.collectAsStateWithLifecycle()
    val running = state.startedAt != null
    val now = ticking(running)
    Text(clockText(state.elapsed(now) - 999), style = MaterialTheme.typography.displayLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) {
            BigButton(if (running) R.string.timer_pause else R.string.timer_start) { if (running) viewModel.stopwatch.stop() else viewModel.stopwatch.start() }
        }
        Box(Modifier.weight(1f)) {
            BigButton(if (running) R.string.stopwatch_lap else R.string.stopwatch_reset) { if (running) viewModel.stopwatch.lap() else viewModel.stopwatch.reset() }
        }
    }
    state.laps.forEachIndexed { i, lap ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.stopwatch_lap_number, i + 1))
            Text(clockText(lap - 999))
        }
    }
}

@Composable
private fun Items(list: String, items: List<ListItem>, viewModel: ListsViewModel, canDelete: Boolean, onDeleted: () -> Unit) {
    var text by rememberSaveable(list) { mutableStateOf("") }
    var clearing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val add = { if (text.isNotBlank()) { viewModel.addItem(list, text); text = "" } }
    OutlinedTextField(
        text, { text = it }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.lists_add_item)) },
        trailingIcon = { IconButton(add) { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.lists_add)) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { add() }),
    )
    if (items.isEmpty()) Hint(stringResource(R.string.lists_empty))
    items.forEach { item ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = 52.dp).toggleable(item.done, role = Role.Checkbox) { viewModel.setDone(item, it) },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(item.done, null)
                Text(
                    item.text,
                    color = MaterialTheme.colorScheme.run { if (item.done) onSurfaceVariant else onSurface },
                    style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (item.done) TextDecoration.LineThrough else null),
                )
            }
            IconButton({ viewModel.delete(item) }) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete)) }
        }
    }
    if (items.isNotEmpty()) OutlinedButton({ clearing = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.lists_clear)) }
    if (canDelete) OutlinedButton({ deleting = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.lists_delete)) }
    if (clearing || deleting) {
        ConfirmDialog(
            stringResource(if (clearing) R.string.lists_clear else R.string.lists_delete), stringResource(R.string.lists_clear_body), R.string.delete,
            onDismiss = { clearing = false; deleting = false },
        ) { if (clearing) viewModel.clear(list) else { viewModel.deleteList(list); onDeleted() } }
    }
}
