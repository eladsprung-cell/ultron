package app.ultron.assistant.ui.settings

import app.ultron.assistant.core.settings.UltronSettings
import androidx.compose.ui.unit.dp
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultron.assistant.R
import app.ultron.assistant.core.phone.launch
import app.ultron.assistant.core.settings.SpeechLanguage
import app.ultron.assistant.core.speech.Language
import app.ultron.assistant.core.speech.VoiceGender
import app.ultron.assistant.core.speech.VoiceOption
import app.ultron.assistant.core.speech.VoiceStatus
import app.ultron.assistant.ui.components.BigButton
import app.ultron.assistant.ui.components.ChoiceRow
import app.ultron.assistant.ui.components.Hint
import app.ultron.assistant.ui.components.Page
import app.ultron.assistant.ui.components.Panel
import app.ultron.assistant.ui.components.SectionTitle
import app.ultron.assistant.ui.components.SwitchRow
import java.util.Locale
import kotlin.math.roundToInt

internal const val HEBREW_SAMPLE = "שלום, אני אולטרון."
/** A glad sentence, a question and a sorry one. */
internal const val HEBREW_FEELING = "מעולה, הכול מוכן! רוצה לשמוע עוד? מצטער, זה לא הצליח."
internal const val ENGLISH_FEELING = "Great, everything is ready! Do you want to hear more? Sorry, that did not work."
internal const val ENGLISH_SAMPLE = "Hello, I am Ultron."

/** Ready-made voices. Each one sets the pitch, the speed and the effects. */
internal data class VoicePreset(@param:StringRes val title: Int, val pitch: Float, val rate: Float, val robotic: Boolean = false, val echo: Boolean = false, val deep: Boolean = false, val human: Boolean = false) {
    fun use(now: UltronSettings) = now.copy(humanRobot = human, voicePitch = pitch, speechRate = rate, robotic = robotic, voiceEcho = echo, voiceDeep = deep)
    fun fits(now: UltronSettings) = use(now) == now
}
internal val PRESETS = listOf(
    VoicePreset(R.string.human_title, 1f, 1f, human = true), VoicePreset(R.string.voice_natural, 1f, 1f), VoicePreset(R.string.voice_machine, 0.9f, 1f, robotic = true), VoicePreset(R.string.voice_hall, 1f, 0.9f, echo = true, deep = true),
    VoicePreset(R.string.voice_giant, 0.8f, 0.9f, deep = true), VoicePreset(R.string.voice_quick, 1.2f, 1.3f),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceScreen(onBack: () -> Unit, viewModel: AssistantViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val voices by viewModel.voices.collectAsStateWithLifecycle()
    // Looks again after returning from a voice download.
    LifecycleResumeEffect(viewModel) {
        viewModel.loadVoices()
        onPauseOrDispose { }
    }

    Page(R.string.settings_voice, onBack) {
        Panel {
            SectionTitle(R.string.voice_listen_title)
            Text(stringResource(R.string.voice_language))
            Column(Modifier.selectableGroup()) {
                listOf(
                    SpeechLanguage.AUTO to R.string.voice_auto,
                    SpeechLanguage.HEBREW to R.string.language_hebrew,
                    SpeechLanguage.ENGLISH to R.string.language_english,
                ).forEach { (language, label) ->
                    ChoiceRow(stringResource(label), settings.speechLanguage == language) {
                        viewModel.change { it.copy(speechLanguage = language) }
                    }
                }
            }
            Hint(stringResource(R.string.voice_auto_note))
            Text(stringResource(R.string.voice_answer_language))
            Column(Modifier.selectableGroup()) {
                listOf(
                    SpeechLanguage.AUTO to R.string.voice_answer_auto,
                    SpeechLanguage.HEBREW to R.string.language_hebrew,
                    SpeechLanguage.ENGLISH to R.string.language_english,
                ).forEach { (language, label) ->
                    ChoiceRow(stringResource(label), settings.answerLanguage == language) { viewModel.change { it.copy(answerLanguage = language) } }
                }
            }
            val silence = stringResource(R.string.voice_silence, settings.silenceSeconds)
            Text(silence)
            Slider(
                settings.silenceSeconds.toFloat(),
                { value -> viewModel.change { it.copy(silenceSeconds = value.roundToInt()) } },
                Modifier.semantics { contentDescription = silence },
                valueRange = 1f..8f,
                steps = 6,
            )
            Hint(stringResource(R.string.voice_silence_note))
        }
        Panel {
            SectionTitle(R.string.voice_speak_title)
            SwitchRow(R.string.voice_speak_typed, null, settings.speakTypedReplies) { on ->
                viewModel.change { it.copy(speakTypedReplies = on) }
            }
            SwitchRow(R.string.voice_interrupt, R.string.voice_interrupt_note, settings.interruptByVoice) { on ->
                viewModel.change { it.copy(interruptByVoice = on) }
            }
            if (settings.interruptByVoice) SwitchRow(R.string.interrupt_speaker, R.string.interrupt_speaker_note, settings.interruptSpeaker) { on -> viewModel.change { it.copy(interruptSpeaker = on) } }
            Text(stringResource(R.string.length_title))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                app.ultron.assistant.core.settings.AnswerLength.entries.zip(listOf(R.string.length_normal, R.string.length_short, R.string.length_long, R.string.length_only)).forEach { (one, name) ->
                    androidx.compose.material3.FilterChip(settings.answerLength == one, { viewModel.change { it.copy(answerLength = one) } }, { Text(stringResource(name)) })
                }
            }
            Hint(stringResource(R.string.length_note))
            SwitchRow(R.string.pvoice_title, R.string.pvoice_note, settings.personaVoices) { on -> viewModel.change { it.copy(personaVoices = on) } }
            if (settings.personaVoices) {
                val name = settings.ownPersona ?: settings.personality.title.inLanguage(app.ultron.assistant.ui.lists.screenLanguage())
                val kept = app.ultron.assistant.core.persona.PersonaVoices.isOwn(settings)
                Hint(stringResource(if (kept) R.string.pvoice_own else R.string.pvoice_ready, name))
                app.ultron.assistant.ui.components.BigButton(R.string.pvoice_keep) { viewModel.change(app.ultron.assistant.core.persona.PersonaVoices::keep); viewModel.saySample(HEBREW_SAMPLE, ENGLISH_SAMPLE) }
                if (kept) app.ultron.assistant.ui.components.BigButton(R.string.pvoice_forget) { viewModel.change(app.ultron.assistant.core.persona.PersonaVoices::forget) }
            }
            val rate = stringResource(R.string.voice_rate, String.format(Locale.ROOT, "%.1f", settings.speechRate))
            Text(rate)
            Slider(
                settings.speechRate,
                { value -> viewModel.change { it.copy(speechRate = (value * 10).roundToInt() / 10f) } },
                Modifier.semantics { contentDescription = rate },
                valueRange = 0.5f..2f,
                steps = 14,
                onValueChangeFinished = { viewModel.saySample(HEBREW_SAMPLE, ENGLISH_SAMPLE) },
            )
            val pitch = stringResource(R.string.voice_pitch, String.format(Locale.ROOT, "%.1f", settings.voicePitch))
            Text(pitch)
            Slider(
                settings.voicePitch,
                { value -> viewModel.change { it.copy(voicePitch = (value * 10).roundToInt() / 10f) } },
                Modifier.semantics { contentDescription = pitch },
                valueRange = 0.5f..1.5f,
                steps = 9,
                onValueChangeFinished = { viewModel.saySample(HEBREW_SAMPLE, ENGLISH_SAMPLE) },
            )
            SwitchRow(R.string.human_title, R.string.human_note, settings.humanRobot) { on -> viewModel.change { it.copy(humanRobot = on) }; viewModel.saySample(HEBREW_FEELING, ENGLISH_FEELING) }
            if (settings.humanRobot) {
                val robot = stringResource(R.string.human_amount, (settings.robotAmount * 100).roundToInt())
                Text(robot)
                Slider(settings.robotAmount, { value -> viewModel.change { it.copy(robotAmount = (value * 20).roundToInt() / 20f) } }, Modifier.semantics { contentDescription = robot }, onValueChangeFinished = { viewModel.saySample(HEBREW_FEELING, ENGLISH_FEELING) })
                Hint(stringResource(R.string.human_ends))
            }
            SwitchRow(R.string.expressive_title, R.string.expressive_note, settings.expressive) { on -> viewModel.change { it.copy(expressive = on) }; viewModel.saySample(HEBREW_FEELING, ENGLISH_FEELING) }
            Text(stringResource(R.string.voice_presets))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PRESETS.forEach { one ->
                    FilterChip(one.fits(settings), { viewModel.change(one::use); viewModel.saySample(HEBREW_SAMPLE, ENGLISH_SAMPLE) }, { Text(stringResource(one.title)) }, Modifier.heightIn(min = 48.dp))
                }
            }
            SwitchRow(R.string.voice_echo, null, settings.voiceEcho) { on -> viewModel.change { it.copy(voiceEcho = on) } }
            SwitchRow(R.string.voice_deep, null, settings.voiceDeep) { on -> viewModel.change { it.copy(voiceDeep = on) } }
            SwitchRow(R.string.voice_robotic, R.string.voice_robotic_note, settings.robotic) { on ->
                viewModel.change { it.copy(robotic = on) }
            }
            BigButton(R.string.voice_try) { viewModel.saySample(HEBREW_SAMPLE, ENGLISH_SAMPLE) }
            Hint(stringResource(R.string.voice_gender_note))
        }
        Panel {
            SectionTitle(R.string.voice_follow_up)
            Hint(stringResource(R.string.voice_follow_up_note))
            Column(Modifier.selectableGroup()) {
                listOf(0, 5, 8, 15).forEach { seconds ->
                    ChoiceRow(if (seconds == 0) stringResource(R.string.voice_follow_up_off) else stringResource(R.string.voice_follow_up_seconds, seconds), settings.followUpSeconds == seconds) {
                        viewModel.change { it.copy(followUpSeconds = seconds) }
                    }
                }
            }
        }
        Voices(R.string.voice_hebrew, voices[Language.HEBREW], settings.hebrewVoice) {
            viewModel.chooseVoice(Language.HEBREW, it, HEBREW_SAMPLE)
        }
        Voices(R.string.voice_english, voices[Language.ENGLISH], settings.englishVoice) {
            viewModel.chooseVoice(Language.ENGLISH, it, ENGLISH_SAMPLE)
        }
    }
}

@Composable
internal fun Voices(@StringRes title: Int, voices: VoicesUi?, chosen: String?, choose: (String?) -> Unit) = Panel {
    val context = LocalContext.current
    SectionTitle(title)
    if (voices == null) return@Panel
    if (voices.status != VoiceStatus.READY) {
        Text(stringResource(R.string.voice_missing))
        Hint(stringResource(R.string.voice_missing_help))
        BigButton(R.string.voice_install) { context.open(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA) }
        OutlinedButton({ context.open("com.android.settings.TTS_SETTINGS") }, Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.voice_tts_settings))
        }
        return@Panel
    }
    Column(Modifier.selectableGroup()) {
        ChoiceRow(stringResource(R.string.voice_default), chosen == null) { choose(null) }
        voices.options.forEach { voice ->
            ChoiceRow(if (voice.name == app.ultron.assistant.core.speech.OwnVoice.ID) stringResource(R.string.ownvoice_title) else voice.name, chosen == voice.name, voice.note()) { choose(voice.name) }
        }
    }
}

@Composable
private fun VoiceOption.note(): String? = listOfNotNull(
    when (gender) {
        VoiceGender.MALE -> stringResource(R.string.voice_male)
        VoiceGender.FEMALE -> stringResource(R.string.voice_female)
        null -> null
    },
    if (needsInternet) stringResource(R.string.voice_online) else null,
    if (!installed) stringResource(R.string.voice_not_installed) else null,
).takeIf { it.isNotEmpty() }?.joinToString(" · ")

/** The speech screens are not on every phone. The general settings always are. */
private fun Context.open(action: String) { if (!launch(Intent(action))) launch(Intent(Settings.ACTION_SETTINGS)) }
