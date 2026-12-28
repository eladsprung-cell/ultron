package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.chat.Learned
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SwitchRow

/** The switches of the version 2 features. */
@Composable
fun ExtrasScreen(onBack: () -> Unit, open: (String) -> Unit, viewModel: AssistantViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    Page(R.string.extras, onBack) {
        Panel {
            SwitchRow(R.string.extras_modes, R.string.extras_modes_note, settings.autoModes) { on -> viewModel.change { it.copy(autoModes = on) } }
            if (settings.autoModes) app.ultron.assistant.core.situation.Situation.entries.forEach { mode ->
                SwitchRow(
                    when (mode) { app.ultron.assistant.core.situation.Situation.MEETING -> R.string.mode_meeting; app.ultron.assistant.core.situation.Situation.NOISE -> R.string.mode_noise; app.ultron.assistant.core.situation.Situation.NIGHT -> R.string.mode_night; app.ultron.assistant.core.situation.Situation.HURRY -> R.string.mode_hurry; app.ultron.assistant.core.situation.Situation.MUSIC -> R.string.mode_music },
                    null, mode.name !in settings.modesOff,
                ) { on -> viewModel.change { it.copy(modesOff = it.modesOff - "${mode.name}?" - mode.name + if (on) emptySet() else setOf(mode.name)) } }
            }
        }
        Panel {
            SwitchRow(R.string.extras_learn, R.string.extras_learn_note, settings.learnWords) { on -> viewModel.change { it.copy(learnWords = on) } }
            val words = remember(settings.learned) { Learned.read(settings.learned).filter { it.known } }
            words.takeLast(30).asReversed().forEach { one ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(one.text, Modifier.weight(1f))
                    TextButton({ viewModel.change { it.copy(learned = Learned.write(Learned.forget(Learned.read(it.learned), one.text))) } }) { Text(stringResource(R.string.extras_learn_forget)) }
                }
            }
            if (settings.learned.length > 2) BigButton(R.string.extras_learn_forget_all) { viewModel.change { it.copy(learned = "") } }
        }
        Panel {
            SwitchRow(R.string.extras_save, R.string.extras_save_note, settings.saveScreens) { on -> viewModel.change { it.copy(saveScreens = on) } }
            BigButton(R.string.saved_title) { open("saved") }
        }
        Panel {
            SwitchRow(R.string.extras_groups, R.string.extras_groups_note, settings.groupCatchUp) { on -> viewModel.change { it.copy(groupCatchUp = on) } }
            var name by rememberSaveable(settings.myName) { mutableStateOf(settings.myName) }
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.extras_name)) }, singleLine = true)
            Hint(stringResource(R.string.extras_name_note))
            if (name != settings.myName) BigButton(R.string.save) { viewModel.change { it.copy(myName = name.trim()) } }
        }
        Panel {
            SwitchRow(R.string.extras_look, R.string.extras_look_note, settings.askPictures) { on -> viewModel.change { it.copy(askPictures = on) } }
            BigButton(R.string.look_title, enabled = settings.askPictures) { open("look") }
        }
        Panel {
            SwitchRow(R.string.extras_teach, R.string.extras_teach_note, settings.teachTasks) { on -> viewModel.change { it.copy(teachTasks = on) } }
            BigButton(R.string.taught_title, enabled = settings.teachTasks) { open("taught") }
        }
        Panel {
            SwitchRow(R.string.extras_transit, R.string.extras_transit_note, settings.transit) { on -> viewModel.change { it.copy(transit = on) } }
            BigButton(R.string.transit_title, enabled = settings.transit) { open("transit") }
        }
        Panel {
            SwitchRow(R.string.friends_title, R.string.friends_on_note, settings.friends) { on -> viewModel.change { it.copy(friends = on) } }
            BigButton(R.string.friends_title, enabled = settings.friends) { open("friends") }
        }
        Panel { SwitchRow(R.string.extras_own, R.string.extras_own_note, settings.ownApps) { on -> viewModel.change { it.copy(ownApps = on) } } }
        Panel {
            SwitchRow(R.string.extras_games, R.string.extras_games_note, settings.games) { on -> viewModel.change { it.copy(games = on) } }
            BigButton(R.string.games_title, enabled = settings.games) { open("games") }
        }
    }
}
