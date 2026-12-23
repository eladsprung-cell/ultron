package app.ultron.assistant.ui.messages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.messages.Alert
import app.ultron.assistant.core.messages.Alerts
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.IncomingMessages
import app.ultron.assistant.core.messages.Replies
import app.ultron.assistant.core.messages.SmartQuiet
import app.ultron.assistant.core.phone.AppEntry
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.ui.settings.AlertsViewModel
import app.ultron.assistant.ui.settings.AssistantViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow

@HiltViewModel
class HeldViewModel @Inject constructor(private val quiet: SmartQuiet, private val alerts: Alerts) : ViewModel() {
    val all = MutableStateFlow<List<Alert>>(emptyList())
    val next = MutableStateFlow(0L)
    val failed = MutableStateFlow(false)
    init { look() }
    fun look() { all.value = quiet.list(); next.value = quiet.next }
    fun open(alert: Alert) { failed.value = !alerts.open(alert.key); look() }
}

/** Everything that smart quiet holds, or held until the last summary. A tap opens it. */
@Composable
fun HeldScreen(onBack: () -> Unit, viewModel: HeldViewModel = hiltViewModel()) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.look() }
    val all by viewModel.all.collectAsStateWithLifecycle(); val next by viewModel.next.collectAsStateWithLifecycle(); val failed by viewModel.failed.collectAsStateWithLifecycle()
    Page(R.string.held_title, onBack) {
        if (next > 0) Hint(stringResource(R.string.held_next, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(next))))
        if (failed) Text(stringResource(R.string.held_failed))
        if (all.isEmpty()) Hint(stringResource(R.string.held_empty))
        all.groupBy { it.appName }.forEach { (app, of) ->
            Text(app, style = MaterialTheme.typography.titleMedium)
            of.forEach { alert ->
                Panel(Modifier.clickable(role = Role.Button) { viewModel.open(alert) }) {
                    Text(IncomingMessages.cleanTitle(alert.title), style = MaterialTheme.typography.titleSmall)
                    alert.lines.takeLast(3).forEach { Text(it.text, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}

@Composable
internal fun People(people: Set<String>, change: (Set<String>) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.driving_person)) }, singleLine = true)
    if (name.isNotBlank()) BigButton(R.string.driving_add) { change(people + name.trim()); name = "" }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { people.filter { it != Replies.EVERYONE }.sorted().forEach { one -> FilterChip(true, { change(people - one) }, { Text("$one ✕") }) } }
}

/** What smart quiet lets through, and how often it tells about the rest. */
@Composable
fun QuietScreen(onBack: () -> Unit, viewModel: AssistantViewModel = hiltViewModel(), list: AlertsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val apps by produceState(emptyList<AppEntry>()) { value = list.installed() }
    Page(R.string.quiet_title, onBack) {
        Panel {
            SectionTitle(R.string.quiet_every)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30, 60, 120, 180, 240).forEach { minutes -> FilterChip(settings.quietEvery == minutes, { viewModel.change { it.copy(quietEvery = minutes) } }, { Text(if (minutes < 60) stringResource(R.string.quiet_minutes, minutes) else stringResource(R.string.quiet_hours, minutes / 60)) }) }
            }
            SwitchRow(R.string.quiet_aloud, R.string.quiet_aloud_note, settings.quietAloud) { on -> viewModel.change { it.copy(quietAloud = on) } }
        }
        Panel { Hint(stringResource(R.string.quiet_limits)) }
        Panel {
            SectionTitle(R.string.quiet_people)
            Hint(stringResource(R.string.quiet_people_note))
            People(settings.quietPeople) { now -> viewModel.change { it.copy(quietPeople = now) } }
        }
        Panel {
            SectionTitle(R.string.quiet_apps)
            Hint(stringResource(R.string.quiet_apps_note))
            apps.forEach { app ->
                val on = app.packageName in settings.quietApps
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(on, role = Role.Switch) { now -> viewModel.change { it.copy(quietApps = if (now) it.quietApps + app.packageName else it.quietApps - app.packageName) } },
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text(app.name, Modifier.weight(1f)); Switch(on, onCheckedChange = null) }
            }
        }
    }
}

/** For which chat apps and people short answers are offered. */
@Composable
fun RepliesScreen(onBack: () -> Unit, viewModel: AssistantViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val hebrew = screenLanguage() == Language.HEBREW
    Page(R.string.replies_title, onBack) {
        Hint(stringResource(R.string.replies_how))
        Panel {
            SectionTitle(R.string.replies_apps)
            ChatApp.entries.filter { it.packages.isNotEmpty() }.forEach { app ->
                val on = app.name in settings.replyApps
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(on, role = Role.Switch) { now -> viewModel.change { it.copy(replyApps = if (now) it.replyApps + app.name else it.replyApps - app.name) } },
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text(if (hebrew) app.hebrew else app.english, Modifier.weight(1f)); Switch(on, onCheckedChange = null) }
            }
        }
        Panel {
            SectionTitle(R.string.replies_people)
            SwitchRow(R.string.replies_everyone, null, Replies.EVERYONE in settings.replyPeople) { on -> viewModel.change { it.copy(replyPeople = if (on) it.replyPeople + Replies.EVERYONE else it.replyPeople - Replies.EVERYONE) } }
            if (Replies.EVERYONE !in settings.replyPeople) People(settings.replyPeople) { now -> viewModel.change { it.copy(replyPeople = now) } }
        }
    }
}
