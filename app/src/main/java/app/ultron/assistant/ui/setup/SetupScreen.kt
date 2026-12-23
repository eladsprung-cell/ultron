package app.ultron.assistant.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionStatus
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.VoiceStatus
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import app.ultron.assistant.ui.settings.AskPermission
import app.ultron.assistant.ui.settings.AssistantViewModel
import app.ultron.assistant.ui.settings.ENGLISH_SAMPLE
import app.ultron.assistant.ui.settings.HEBREW_SAMPLE
import app.ultron.assistant.ui.settings.KeyPanel
import app.ultron.assistant.ui.settings.LanguagePanel
import app.ultron.assistant.ui.settings.ReadingChoice
import app.ultron.assistant.ui.settings.SettingsViewModel
import app.ultron.assistant.ui.settings.AlwaysOn
import app.ultron.assistant.ui.settings.TestPanel
import app.ultron.assistant.ui.settings.Voices
import app.ultron.assistant.ui.settings.WakeViewModel

/** The permissions worth asking for at the start, the most useful first. The others wait until a feature needs them. */
internal val SETUP_PERMISSIONS = listOf(
    AppPermission.MICROPHONE, AppPermission.NOTIFICATIONS, AppPermission.OVERLAY, AppPermission.BATTERY, AppPermission.ACCESSIBILITY, AppPermission.CONTACTS, AppPermission.PHONE, AppPermission.LOCATION,
)

private const val LANGUAGE = 0
private const val VOICE = 1
private const val CHARACTER = 2
private const val PERMISSIONS = 3
private val KEY = PERMISSIONS + SETUP_PERMISSIONS.size
private val WAKE = KEY + 1
private val LOCK = WAKE + 1
private val EXTRAS = LOCK + 1
private val END = EXTRAS + 1
internal val SETUP_STEPS = END + 1

/** A friendly start for someone who knows nothing about Ultron. Every step can be skipped, and the whole of it too. */
@Composable
fun SetupScreen(
    onDone: () -> Unit, permissions: SettingsViewModel = hiltViewModel(), assistant: AssistantViewModel = hiltViewModel(), wake: WakeViewModel = hiltViewModel(),
) {
    var step by rememberSaveable { mutableIntStateOf(LANGUAGE) }
    val asked by permissions.permissions.collectAsStateWithLifecycle()
    val hasKey by assistant.hasKey.collectAsStateWithLifecycle()
    val settings by assistant.settings.collectAsStateWithLifecycle()
    var isAssistant by remember { mutableStateOf(wake.isAssistant()) }
    LifecycleResumeEffect(permissions) {
        isAssistant = wake.isAssistant()
        permissions.refreshPermissions()
        assistant.loadVoices()
        onPauseOrDispose { }
    }
    BackHandler(step > LANGUAGE) { step-- }
    val permission = SETUP_PERMISSIONS.getOrNull(step - PERMISSIONS)
    fun on(which: AppPermission) = asked.statuses[which] == PermissionStatus.ON
    // "Skip" when the step was not done, so that nobody feels forced.
    val open = permission?.let { !on(it) } ?: (step == KEY && !hasKey || step == WAKE && !settings.wakeOn)

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            val progress = stringResource(R.string.setup_step, step + 1, END + 1)
            Text(progress, Modifier.padding(top = 12.dp, bottom = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator({ (step + 1f) / (END + 1) }, Modifier.fillMaxWidth())
            key(step) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Title(
                        when (step) {
                            LANGUAGE -> R.string.setup_hello
                            VOICE -> R.string.setup_voice
                            CHARACTER -> R.string.setup_character
                            EXTRAS -> R.string.setup_extras
                            KEY -> R.string.setup_key
                            WAKE -> R.string.setup_wake
                            LOCK -> R.string.setup_lock
                            END -> R.string.setup_end
                            else -> R.string.setup_permission
                        },
                    )
                    when (step) {
                        LANGUAGE -> {
                            Text(stringResource(R.string.setup_hello_text))
                            LanguagePanel()
                        }
                        VOICE -> VoiceStep(assistant)
                        CHARACTER -> {
                            Text(stringResource(R.string.setup_character_text))
                            Panel { app.ultron.assistant.ui.settings.Characters() }
                        }
                        EXTRAS -> {
                            Text(stringResource(R.string.setup_extras_text))
                            Panel { Text(stringResource(R.string.setup_extras_list)) }
                            Panel {
                                SectionTitle(R.string.helper_title)
                                Hint(stringResource(R.string.helper_what))
                                Hint(stringResource(R.string.helper_privacy))
                                if (settings.helperOn || on(AppPermission.ACCESSIBILITY) && on(AppPermission.NOTIFICATIONS)) SwitchRow(R.string.helper_switch, R.string.helper_switch_note, settings.helperOn) { on -> assistant.change { it.copy(helperOn = on) } }
                                else Hint(stringResource(R.string.setup_helper_off))
                            }
                        }
                        KEY -> {
                            Text(stringResource(R.string.setup_key_text))
                            KeyPanel(assistant)
                        }
                        WAKE -> {
                            Text(stringResource(R.string.setup_wake_text))
                            val microphone = on(AppPermission.MICROPHONE)
                            if (!microphone) AskPermission(AppPermission.MICROPHONE, PermissionStatus.OFF, permissions)
                            Panel { SwitchRow(R.string.wake_switch, R.string.wake_switch_note, settings.wakeOn && microphone) { if (microphone || !it) wake.switch(it) } }
                            if (settings.wakeOn) AlwaysOn(isAssistant)
                            if (microphone) TestPanel(wake, true)
                        }
                        LOCK -> ReadingChoice(settings.lockedReading) { choice -> assistant.change { it.copy(lockedReading = choice) } }
                        END -> {
                            Text(stringResource(R.string.setup_end_text))
                            Panel { Text(stringResource(R.string.setup_try)) }
                            Hint(stringResource(R.string.setup_end_note))
                        }
                        else -> permission?.let {
                            Text(stringResource(R.string.setup_permission_text))
                            AskPermission(it, asked.statuses.getValue(it), permissions)
                            if (it == AppPermission.ACCESSIBILITY) Hint(stringResource(R.string.guide_restricted_body))
                        }
                    }
                }
            }
            // The buttons move to a second line when the text is large.
            FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val tall = Modifier.heightIn(min = 52.dp)
                if (step > LANGUAGE) OutlinedButton({ step-- }, tall) { Text(stringResource(R.string.back)) }
                if (step < END) TextButton(onDone, tall) { Text(stringResource(R.string.setup_later)) }
                Button({ if (step == END) onDone() else step++ }, tall.weight(1f)) {
                    Text(stringResource(if (step == END) R.string.setup_start else if (open) R.string.setup_skip else R.string.next))
                }
            }
        }
    }
}

@Composable
private fun Title(text: Int) = Text(stringResource(text), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)

@Composable
private fun VoiceStep(viewModel: AssistantViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val voices by viewModel.voices.collectAsStateWithLifecycle()
    Text(stringResource(R.string.setup_voice_text))
    Panel {
        BigButton(R.string.setup_hear) { viewModel.saySample(HEBREW_SAMPLE, ENGLISH_SAMPLE) }
        SwitchRow(R.string.voice_robotic, R.string.voice_robotic_note, settings.robotic) { on -> viewModel.change { it.copy(robotic = on) } }
    }
    // Shown only where something is missing. All the voices are in Settings.
    listOf(Language.HEBREW to R.string.voice_hebrew, Language.ENGLISH to R.string.voice_english).forEach { (language, title) ->
        val found = voices[language]
        if (found != null && found.status != VoiceStatus.READY) Voices(title, found, null) { }
    }
}
