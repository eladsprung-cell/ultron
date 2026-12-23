package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.handy.SleepTimes
import app.ultron.assistant.core.messages.ChatApp
import app.ultron.assistant.core.messages.Replies
import app.ultron.assistant.core.phone.DataPeriod
import app.ultron.assistant.core.phone.DataSum
import app.ultron.assistant.core.phone.DataUse
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.lists.screenLanguage
import app.ultron.assistant.ui.messages.People
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class EverydayViewModel @Inject constructor(private val store: SettingsStore, private val data: DataUse) : ViewModel() {
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UltronSettings())
    fun change(new: (UltronSettings) -> UltronSettings) { viewModelScope.launch { store.update(new) } }
    suspend fun sum(period: DataPeriod, wifi: Boolean): DataSum? = data.sum(period, wifi)
}

/** The nights that were noticed, and the question about quiet hours. */
@Composable
fun SleepTimesScreen(onBack: () -> Unit, viewModel: EverydayViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val nights = remember(settings.sleepNights) { SleepTimes.read(settings.sleepNights) }
    val usual = remember(nights) { SleepTimes.usual(nights) }
    Page(R.string.sleeplearn_title, onBack) {
        if (usual == null) Text(stringResource(R.string.sleeplearn_wait, nights.size.coerceAtMost(7)))
        else Panel {
            val set = settings.quietFrom == usual.first && settings.quietTo == usual.second
            Text(stringResource(if (set) R.string.sleeplearn_set else R.string.sleeplearn_ask, usual.first, usual.second), style = MaterialTheme.typography.titleMedium)
            if (!set) {
                BigButton(R.string.sleeplearn_yes) { viewModel.change { it.copy(quietFrom = usual.first, quietTo = usual.second) } }
                BigButton(R.string.sleeplearn_no) { onBack() }
            }
            Hint(stringResource(R.string.sleeplearn_alarms))
        }
        if (nights.isNotEmpty()) Panel {
            SectionTitle(R.string.sleeplearn_nights)
            nights.takeLast(7).reversed().forEach { Text("${it.day.dayOfMonth}.${it.day.monthValue}   %02d:%02d - %02d:%02d".format(java.util.Locale.ROOT, it.from.hour, it.from.minute, it.to.hour, it.to.minute)) }
            BigButton(R.string.sleeplearn_forget) { viewModel.change { it.copy(sleepNights = "", sleepAsked = "") } }
        }
    }
}

@Composable
fun DataUseScreen(onBack: () -> Unit, viewModel: EverydayViewModel = hiltViewModel()) {
    var wifi by remember { mutableStateOf(false) }
    var period by remember { mutableStateOf(DataPeriod.MONTH) }
    var sum by remember { mutableStateOf<DataSum?>(null) }
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(wifi, period) { sum = viewModel.sum(period, wifi); asked = true }
    Page(R.string.datause_title, onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!wifi, { wifi = false }, { Text(stringResource(R.string.datause_mobile)) })
            FilterChip(wifi, { wifi = true }, { Text("Wi-Fi") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(DataPeriod.TODAY to R.string.datause_today, DataPeriod.WEEK to R.string.datause_week, DataPeriod.MONTH to R.string.datause_month).forEach { (one, name) -> FilterChip(period == one, { period = one }, { Text(stringResource(name)) }) }
        }
        val now = sum
        if (now == null) { if (asked) Text(stringResource(R.string.datause_none)) }
        else Panel {
            Text(DataUse.size(now.total), style = MaterialTheme.typography.headlineMedium)
            now.apps.take(12).forEach { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(if (app.ultron.assistant.core.language.AppLanguage.isHebrew()) it.hebrew else it.name, Modifier.weight(1f)); Text(DataUse.size(it.bytes)) } }
        }
        Hint(stringResource(R.string.datause_company))
    }
}

/** From which apps and people messages are translated. */
@Composable
fun TranslateFromScreen(onBack: () -> Unit, viewModel: EverydayViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val hebrew = screenLanguage() == Language.HEBREW
    Page(R.string.translatein_title, onBack) {
        Hint(stringResource(R.string.translatein_how))
        Panel {
            SectionTitle(R.string.replies_apps)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChatApp.entries.filter { it.packages.isNotEmpty() }.forEach { app ->
                    val on = app.name in settings.translateApps
                    FilterChip(on, { viewModel.change { it.copy(translateApps = if (on) it.translateApps - app.name else it.translateApps + app.name) } }, { Text(if (hebrew) app.hebrew else app.english) })
                }
            }
        }
        Panel {
            SectionTitle(R.string.replies_people)
            SwitchRow(R.string.replies_everyone, null, Replies.EVERYONE in settings.translatePeople) { on -> viewModel.change { it.copy(translatePeople = if (on) it.translatePeople + Replies.EVERYONE else it.translatePeople - Replies.EVERYONE) } }
            if (Replies.EVERYONE !in settings.translatePeople) People(settings.translatePeople) { now -> viewModel.change { it.copy(translatePeople = now) } }
        }
        SwitchRow(R.string.translatein_aloud, null, settings.translateAloud) { on -> viewModel.change { it.copy(translateAloud = on) } }
    }
}
