package app.ultron.assistant.ui.settings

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
internal const val ENGLISH_SAMPLE = "Hello, I am Ultron."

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
            SwitchRow(R.string.voice_robotic, R.string.voice_robotic_note, settings.robotic) { on ->
                viewModel.change { it.copy(robotic = on) }
            }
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
            ChoiceRow(voice.name, chosen == voice.name, voice.note()) { choose(voice.name) }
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
