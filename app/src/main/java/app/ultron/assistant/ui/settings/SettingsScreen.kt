package app.ultron.assistant.ui.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.BuildConfig
import app.ultron.assistant.R
import app.ultron.assistant.core.language.AppLanguage
import app.ultron.assistant.core.update.UpdateState
import app.ultron.assistant.ui.components.ChoiceRow
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.Wanted
import app.ultron.assistant.ui.nav.SettingsRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(open: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val update by viewModel.update.collectAsStateWithLifecycle()
    val available = update as? UpdateState.Available
    val hasKey by viewModel.hasKey.collectAsStateWithLifecycle()

    var asked by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    var search by remember { mutableStateOf<SettingsSearch?>(null) }
    var found by remember { mutableStateOf<List<Setting>?>(null) }
    LaunchedEffect(asked) {
        found = if (asked.isBlank()) null else withContext(Dispatchers.Default) { (search ?: SettingsSearch(context)).let { it to it.find(asked) } }.let { (one, list) -> search = one; list }
    }
    BackHandler(asked.isNotEmpty()) { asked = "" }

    Page(R.string.tab_settings) {
        OutlinedTextField(
            asked, { asked = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.settings_search)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            trailingIcon = { if (asked.isNotEmpty()) IconButton({ asked = "" }) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.settings_search_clear)) } },
        )
        if (asked.isNotBlank()) {
            val list = found
            if (list != null && list.isEmpty()) Text(stringResource(R.string.settings_search_none))
            list?.forEach { one -> LinkRow(one.name, if (one.name == one.page) one.note?.let { stringResource(it) }.orEmpty() else stringResource(one.page)) { Wanted.setting = one.name.takeIf { it != one.page }; open(one.route) } }
            return@Page
        }
        LanguagePanel()
        LinkRow(R.string.phone_test, stringResource(R.string.phone_test_hint)) { open(SettingsRoute.PHONE_TEST) }
        LinkRow(
            R.string.settings_brain,
            stringResource(if (hasKey) R.string.settings_brain_on else R.string.settings_brain_off),
        ) { open(SettingsRoute.BRAIN) }
        LinkRow(R.string.settings_offline, stringResource(R.string.settings_offline_hint)) { open(SettingsRoute.OFFLINE) }
        LinkRow(R.string.taught_title, stringResource(R.string.taught_hint)) { open("taught") }
        LinkRow(R.string.abilities_title, stringResource(R.string.abilities_hint)) { open("abilities") }
        LinkRow(R.string.driving_title, stringResource(R.string.driving_hint)) { open("drive_settings") }
        LinkRow(R.string.caller_title, stringResource(R.string.caller_hint)) { open("caller") }
        LinkRow(R.string.side_title, stringResource(R.string.side_hint)) { open("side_key") }
        LinkRow(R.string.people_title, stringResource(R.string.people_hint)) { open("learn_people") }
        LinkRow(R.string.phrases_title, stringResource(R.string.phrases_hint)) { open("phrases") }
        LinkRow(R.string.unable_title, stringResource(R.string.unable_hint)) { open("unable") }
        LinkRow(R.string.friends_title, stringResource(R.string.friends_hint)) { open("friends") }
        LinkRow(R.string.games_title, stringResource(R.string.games_hint)) { open("games") }
        LinkRow(R.string.transit_title, stringResource(R.string.transit_hint)) { open("transit") }
        LinkRow(R.string.helper_title, stringResource(R.string.helper_hint)) { open(SettingsRoute.HELPER) }
        LinkRow(R.string.extras, stringResource(R.string.extras_hint)) { open(SettingsRoute.EXTRAS) }
        LinkRow(R.string.routines, stringResource(R.string.routines_hint)) { open(SettingsRoute.ROUTINES) }
        LinkRow(R.string.proactive, stringResource(R.string.proactive_hint)) { open(SettingsRoute.PROACTIVE) }
        LinkRow(R.string.profiles, stringResource(R.string.profiles_hint)) { open(SettingsRoute.PROFILES) }
        LinkRow(R.string.personality, stringResource(R.string.personality_hint)) { open(SettingsRoute.PERSONALITY) }
        LinkRow(R.string.settings_voice, stringResource(R.string.settings_voice_hint)) { open(SettingsRoute.VOICE) }
        LinkRow(R.string.settings_wake, stringResource(R.string.settings_wake_hint)) { open(SettingsRoute.WAKE) }
        LinkRow(R.string.dictation, stringResource(R.string.settings_dictation_hint)) { open(SettingsRoute.DICTATION) }
        LinkRow(R.string.settings_lock, stringResource(R.string.settings_lock_hint)) { open(SettingsRoute.LOCK) }
        LinkRow(R.string.settings_info, stringResource(R.string.settings_info_hint)) { open(SettingsRoute.INFO) }
        LinkRow(R.string.translate_title, stringResource(R.string.translate_hint)) { open(SettingsRoute.TRANSLATE) }
        LinkRow(R.string.settings_control, stringResource(R.string.settings_control_hint)) { open(SettingsRoute.CONTROL) }
        LinkRow(R.string.settings_alerts, stringResource(R.string.settings_alerts_hint)) { open(SettingsRoute.ALERTS) }
        LinkRow(R.string.settings_memory, stringResource(R.string.settings_memory_hint)) { open(SettingsRoute.MEMORY) }
        LinkRow(R.string.settings_privacy, stringResource(R.string.settings_privacy_hint)) { open(SettingsRoute.PRIVACY) }
        LinkRow(R.string.backup, stringResource(R.string.backup_hint)) { open(SettingsRoute.BACKUP) }
        LinkRow(R.string.permissions, stringResource(R.string.settings_permissions_hint)) { open(SettingsRoute.PERMISSIONS) }
        LinkRow(R.string.setup_again, stringResource(R.string.setup_again_hint), onClick = viewModel::openSetup)
        LinkRow(R.string.settings_guide, stringResource(R.string.settings_guide_hint)) { open(SettingsRoute.GUIDE) }
        LinkRow(
            R.string.settings_updates,
            if (available != null) {
                stringResource(R.string.settings_updates_new, available.release.version.toString())
            } else {
                stringResource(R.string.settings_updates_hint, BuildConfig.VERSION_NAME)
            },
            highlight = available != null,
        ) { open(SettingsRoute.UPDATES) }
        LinkRow(R.string.feedback, stringResource(R.string.feedback_hint)) { open(SettingsRoute.FEEDBACK) }
        LinkRow(R.string.settings_core, stringResource(R.string.settings_core_hint)) { open(SettingsRoute.CORE) }
    }
}

@Composable
internal fun LanguagePanel() = Panel {
    SectionTitle(R.string.language)
    // Choosing a language recreates the screen, so reading the value once is enough.
    val current = AppLanguage.current()
    Column(Modifier.selectableGroup()) {
        ChoiceRow(stringResource(R.string.language_system), current == AppLanguage.SYSTEM) { AppLanguage.SYSTEM.apply() }
        ChoiceRow(stringResource(R.string.language_hebrew), current == AppLanguage.HEBREW) { AppLanguage.HEBREW.apply() }
        ChoiceRow(stringResource(R.string.language_english), current == AppLanguage.ENGLISH) { AppLanguage.ENGLISH.apply() }
    }
}

@Composable
private fun LinkRow(@StringRes title: Int, hint: String, highlight: Boolean = false, onClick: () -> Unit) = Card(
    onClick,
    Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.run { if (highlight) primaryContainer else surfaceContainer },
    ),
) {
    Row(Modifier.padding(16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            if (highlight) Text(hint, style = MaterialTheme.typography.bodyMedium) else if (hint.isNotEmpty()) Hint(hint)
        }
        Icon(painterResource(R.drawable.ic_forward), contentDescription = null)
    }
}
