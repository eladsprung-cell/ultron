package app.ultron.assistant.ui.offline

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.ultron.assistant.R
import app.ultron.assistant.core.offline.Comparison
import app.ultron.assistant.core.offline.Heard
import app.ultron.assistant.core.offline.LocalBrain
import app.ultron.assistant.core.offline.ModelProblem
import app.ultron.assistant.core.offline.ModelState
import app.ultron.assistant.core.offline.ModelStore
import app.ultron.assistant.core.offline.PhoneHearing
import app.ultron.assistant.core.offline.PhoneLanguages
import app.ultron.assistant.core.offline.megabytes
import app.ultron.assistant.core.offline.ModelUse
import app.ultron.assistant.core.offline.OFFLINE_MODELS
import app.ultron.assistant.core.offline.OfflineModel
import app.ultron.assistant.core.Accuracy
import app.ultron.assistant.core.action.DeviceState
import app.ultron.assistant.core.command.CommandEngine
import app.ultron.assistant.core.offline.judged
import app.ultron.assistant.core.offline.SpeechComparison
import app.ultron.assistant.core.offline.TEST_SENTENCES
import app.ultron.assistant.core.settings.HearWith
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.core.settings.ThinkWith
import app.ultron.assistant.core.settings.UltronSettings
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.wake.Wake
import app.ultron.assistant.ui.chat.label
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.ChoiceRow
import app.ultron.assistant.ui.components.ConfirmDialog
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.lists.screenLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TestState(val language: Language = Language.HEBREW, val at: Int = 0, val recording: Boolean = false, val working: Boolean = false, val silent: Boolean = false, val results: Map<Language, List<Heard>> = emptyMap()) {
    val sentence get() = TEST_SENTENCES.getValue(language).getOrNull(at)
    fun comparison(language: Language) = results[language]?.takeIf { it.isNotEmpty() }?.let(Comparison::of)
}

@HiltViewModel
class OfflineViewModel @Inject constructor(private val models: ModelStore, private val brain: LocalBrain, private val store: SettingsStore, private val comparison: SpeechComparison, private val wake: Wake, private val hearing: PhoneHearing,
    private val commands: CommandEngine, private val device: DeviceState,
) : ViewModel() {
    val state = models.state
    val memory get() = models.memory
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, UltronSettings())
    val test = MutableStateFlow(TestState())
    private var job: Job? = null
    /** What the phone's own recognizer can do without internet. Null when it does not tell. */
    val phone = MutableStateFlow<PhoneLanguages?>(null)
    fun lookAtPhone() = viewModelScope.launch { phone.value = hearing.languages() }
    fun askPhone(language: Language) = viewModelScope.launch { hearing.download(language); phone.value = hearing.languages() }

    fun change(change: (UltronSettings) -> UltronSettings) = viewModelScope.launch { store.update(change) }
    fun start(model: OfflineModel) = models.start(model, settings.value.modelsOnMobile)
    fun pause(model: OfflineModel) = models.pause(model)
    fun delete(model: OfflineModel) = viewModelScope.launch { if (model.use == ModelUse.CHAT) brain.letGo(); models.delete(model) }

    fun choose(language: Language) { stop(); test.update { it.copy(language = language, at = 0, results = it.results - language, silent = false) } }

    fun read() {
        val now = test.value
        val sentence = now.sentence ?: return
        job?.cancel()
        job = viewModelScope.launch {
            // Only one listener can have the microphone.
            wake.testing.value = true
            try {
                test.update { it.copy(recording = true, silent = false) }
                val sound = try { comparison.record() } catch (_: IllegalStateException) { emptyList() } catch (_: SecurityException) { emptyList() }
                test.update { it.copy(recording = false, working = sound.isNotEmpty(), silent = sound.isEmpty()) }
                if (sound.isEmpty()) return@launch
                val online = device.isOnline()
                val heard = comparison.compare(sentence, now.language, sound).let { commands.think { judged(it) } }
                Accuracy.read(now.language, online, Comparison.reading(now.results[now.language].orEmpty() + heard))
                test.update { it.copy(at = it.at + 1, results = it.results + (now.language to it.results[now.language].orEmpty() + heard)) }
            } finally {
                wake.testing.value = false
                test.update { it.copy(recording = false, working = false) }
            }
        }
    }

    fun stop() { job?.cancel() }
}

@Composable
fun OfflineScreen(onBack: () -> Unit, openTest: () -> Unit, viewModel: OfflineViewModel = hiltViewModel()) {
    val states by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val phone by viewModel.phone.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) { viewModel.lookAtPhone(); onPauseOrDispose { } }
    var deleting by remember { mutableStateOf<OfflineModel?>(null) }
    Page(R.string.settings_offline, onBack) {
        Panel { SectionTitle(R.string.offline_works_title); Text(stringResource(R.string.offline_works)) }
        OFFLINE_MODELS.filter { !it.old || states[it.id] == ModelState.Ready }.forEach { model -> ModelPanel(model, states[model.id] ?: ModelState.None, viewModel) { deleting = model } }
        Panel { SwitchRow(R.string.offline_mobile, R.string.offline_mobile_note, settings.modelsOnMobile) { on -> viewModel.change { it.copy(modelsOnMobile = on) } } }
        Panel {
            SectionTitle(R.string.offline_hear)
            Column(Modifier.selectableGroup()) {
                listOf(HearWith.AUTO to R.string.offline_hear_auto, HearWith.ANDROID to R.string.offline_hear_android, HearWith.ULTRON to R.string.offline_hear_ultron).forEach { (choice, label) ->
                    ChoiceRow(stringResource(label), settings.hearWith == choice) { viewModel.change { it.copy(hearWith = choice) } }
                }
            }
            // The phone's own recognizer may already hear a language without internet, and that costs no download.
            phone?.let { known ->
                Language.entries.forEach { language ->
                    val name = language.label()
                    if (language in known.installed) Hint(stringResource(R.string.offline_phone_ready, name))
                    else if (language in known.offered) OutlinedButton({ viewModel.askPhone(language) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.offline_phone_get, name)) }
                    else Hint(stringResource(R.string.offline_phone_never, name))
                }
            }
            OutlinedButton(openTest, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.offline_test)) }
        }
        Panel {
            SectionTitle(R.string.offline_think)
            Column(Modifier.selectableGroup()) {
                listOf(ThinkWith.AUTO to R.string.offline_think_auto, ThinkWith.CLOUD to R.string.offline_think_cloud, ThinkWith.PHONE to R.string.offline_think_phone).forEach { (choice, label) ->
                    ChoiceRow(stringResource(label), settings.thinkWith == choice) { viewModel.change { it.copy(thinkWith = choice) } }
                }
            }
            Hint(stringResource(R.string.offline_think_note))
        }
        Panel {
            SectionTitle(R.string.offline_credits)
            OFFLINE_MODELS.filter { !it.old }.forEach { Hint("${it.credit}\n${it.source}") }
            Hint(stringResource(R.string.offline_wiki))
            Hint("sherpa-onnx, k2-fsa. Apache 2.0\nLiteRT-LM, Google. Apache 2.0\naioswitcher, Tomer Figenblat. Apache 2.0")
        }
    }
    deleting?.let { model ->
        ConfirmDialog(model.name, stringResource(R.string.offline_delete, megabytes(model.size)), R.string.delete, onDismiss = { deleting = null }, onConfirm = { viewModel.delete(model); deleting = null })
    }
}

@Composable
private fun ModelPanel(model: OfflineModel, state: ModelState, viewModel: OfflineViewModel, onDelete: () -> Unit) = Panel {
    val language = screenLanguage()
    val wide = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    Text(model.note.inLanguage(language), style = MaterialTheme.typography.titleMedium)
    Hint("${model.name} · ${megabytes(model.size)}")
    if (model.memory > viewModel.memory) Text(stringResource(R.string.offline_memory, model.memory, viewModel.memory), color = MaterialTheme.colorScheme.error)
    val note = when (state) {
        ModelState.None -> null
        is ModelState.Waiting -> stringResource(R.string.offline_waiting, megabytes(state.done), megabytes(model.size))
        is ModelState.Loading -> stringResource(R.string.offline_loading, megabytes(state.done), megabytes(model.size))
        ModelState.Checking -> stringResource(R.string.offline_checking)
        ModelState.Ready -> stringResource(R.string.offline_ready)
        is ModelState.Failed -> stringResource(
            when (state.problem) {
                ModelProblem.NETWORK -> R.string.offline_bad_network
                ModelProblem.NO_ROOM -> R.string.offline_bad_room
                ModelProblem.DAMAGED -> R.string.offline_bad_file
                ModelProblem.MISSING -> R.string.offline_bad_missing
            },
        )
    }
    note?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.run { if (state is ModelState.Failed) error else primary }) }
    if (state is ModelState.Loading) LinearProgressIndicator({ (state.done.toFloat() / model.size).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
    when (state) {
        ModelState.None, is ModelState.Failed -> BigButton(R.string.offline_download) { viewModel.start(model) }
        is ModelState.Waiting -> { BigButton(R.string.offline_continue) { viewModel.start(model) }; OutlinedButton(onDelete, wide) { Text(stringResource(R.string.delete)) } }
        is ModelState.Loading -> OutlinedButton({ viewModel.pause(model) }, wide) { Text(stringResource(R.string.offline_pause)) }
        ModelState.Checking -> Unit
        ModelState.Ready -> OutlinedButton(onDelete, wide) { Text(stringResource(R.string.delete)) }
    }
}

/** The user reads the same sentences to both recognizers and sees who understood better. */
@Composable
fun HearingTestScreen(onBack: () -> Unit, viewModel: OfflineViewModel = hiltViewModel()) {
    val test by viewModel.test.collectAsStateWithLifecycle()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) viewModel.read() }
    Page(R.string.offline_test, { viewModel.stop(); onBack() }) {
        Panel {
            Text(stringResource(R.string.offline_test_how))
            Hint(stringResource(R.string.accuracy_report))
            Column(Modifier.selectableGroup()) {
                ChoiceRow(stringResource(R.string.language_hebrew), test.language == Language.HEBREW) { viewModel.choose(Language.HEBREW) }
                ChoiceRow(stringResource(R.string.language_english), test.language == Language.ENGLISH) { viewModel.choose(Language.ENGLISH) }
            }
        }
        test.sentence?.let { sentence ->
            Panel {
                Hint(stringResource(R.string.offline_test_number, test.at + 1, TEST_SENTENCES.getValue(test.language).size))
                Text(sentence, style = MaterialTheme.typography.headlineSmall)
                BigButton(if (test.recording) R.string.offline_test_listening else if (test.working) R.string.offline_test_working else R.string.offline_test_read, enabled = !test.recording && !test.working) { ask.launch(Manifest.permission.RECORD_AUDIO) }
                if (test.silent) Text(stringResource(R.string.offline_test_silent), color = MaterialTheme.colorScheme.error)
            }
        }
        test.results[test.language]?.lastOrNull()?.let { last ->
            Panel {
                Text("${stringResource(R.string.offline_test_android)}: ${last.android ?: "-"}")
                Text("${stringResource(R.string.offline_test_ultron)}: ${last.ultron ?: "-"}")
            }
        }
        listOf(Language.HEBREW, Language.ENGLISH).forEach { language ->
            val result = test.comparison(language) ?: return@forEach
            Panel {
                SectionTitle(if (language == Language.HEBREW) R.string.language_hebrew else R.string.language_english)
                Text(stringResource(R.string.offline_test_result, result.count, result.android?.let { "$it%" } ?: "-", result.ultron?.let { "$it%" } ?: "-"))
                if (result.commands > 0) Text(stringResource(R.string.accuracy_commands, result.commands, result.androidRight?.toString() ?: "-", result.ultronRight?.toString() ?: "-"))
                val android = result.android
                val ultron = result.ultron
                Text(stringResource(if (ultron == null) R.string.offline_test_no_model else if (android == null || ultron < android) R.string.offline_test_best_ultron else R.string.offline_test_best_android))
                if (ultron != null) OutlinedButton({ viewModel.change { it.copy(hearWith = if (android == null || ultron < android) HearWith.ULTRON else HearWith.AUTO) } }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.offline_test_use)) }
            }
        }
        Panel {
            SectionTitle(R.string.accuracy_everyday)
            Text(Accuracy.everyday()?.let { stringResource(R.string.accuracy_everyday_result, it, Accuracy.total) } ?: stringResource(R.string.accuracy_everyday_none))
            Hint(stringResource(R.string.accuracy_everyday_how))
        }
    }
}
