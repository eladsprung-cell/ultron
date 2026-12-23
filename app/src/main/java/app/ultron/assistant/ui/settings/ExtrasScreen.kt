package app.ultron.assistant.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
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
            SwitchRow(R.string.extras_general, R.string.extras_general_note, settings.general) { on -> viewModel.change { it.copy(general = on) } }
            BigButton(R.string.abilities_title, enabled = settings.general) { open("abilities") }
        }
        Panel {
            SwitchRow(R.string.phrases_title, R.string.phrases_note, settings.phrases) { on -> viewModel.change { it.copy(phrases = on) } }
            BigButton(R.string.phrases_title, enabled = settings.phrases) { open("phrases") }
        }
        Panel {
            SwitchRow(R.string.habits_title, R.string.habits_note, settings.habits) { on -> viewModel.change { it.copy(habits = on) } }
            SwitchRow(R.string.rules_title, R.string.rules_note, settings.ifThen) { on -> viewModel.change { it.copy(ifThen = on) } }
            SwitchRow(R.string.grow_title, R.string.grow_note, settings.growing) { on -> viewModel.change { it.copy(growing = on) } }
            SwitchRow(R.string.how_title, R.string.how_note, settings.askHow) { on -> viewModel.change { it.copy(askHow = on) } }
            BigButton(R.string.tab_mind) { open("mind") }
        }
        Panel {
            SwitchRow(R.string.float_title, R.string.float_note, settings.floatingCore) { on -> viewModel.change { it.copy(floatingCore = on) } }
            SwitchRow(R.string.boot_title, R.string.boot_note, settings.bootShow) { on -> viewModel.change { it.copy(bootShow = on) } }
        }
        Panel { SwitchRow(R.string.settings_voice_title, R.string.settings_voice_note, settings.settingsByVoice) { on -> viewModel.change { it.copy(settingsByVoice = on) } } }
        Panel {
            BigButton(R.string.driving_title) { open("drive_settings") }
            BigButton(R.string.caller_title) { open("caller") }
            BigButton(R.string.side_title) { open("side_key") }
        }
        Panel {
            SwitchRow(R.string.shabbat_mode, R.string.shabbat_mode_note, settings.shabbatMode) { on -> viewModel.change { it.copy(shabbatMode = on) } }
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
