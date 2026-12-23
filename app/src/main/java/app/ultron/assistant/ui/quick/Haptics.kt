package app.ultron.assistant.ui.quick

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import app.ultron.assistant.core.action.Gate
import app.ultron.assistant.core.chat.ChatEngine
import app.ultron.assistant.core.chat.ChatState
import app.ultron.assistant.core.handy.QuietTimes
import app.ultron.assistant.core.settings.SettingsStore
import app.ultron.assistant.di.MainScope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Each state feels different: one tap, two taps, long-short-long, and three heavy ones. Times are silence and vibration by turns, in milliseconds. */
enum class Feel(internal val times: LongArray, internal val strengths: IntArray, internal val pieces: List<Pair<Int, Float>>) {
    LISTENING(longArrayOf(0, 25), intArrayOf(0, 160), listOf(VibrationEffect.Composition.PRIMITIVE_CLICK to 0.8f)),
    FINISHED(longArrayOf(0, 18, 90, 18), intArrayOf(0, 90, 0, 140), listOf(VibrationEffect.Composition.PRIMITIVE_TICK to 0.6f, VibrationEffect.Composition.PRIMITIVE_CLICK to 0.6f)),
    NEEDS_YES(longArrayOf(0, 70, 80, 25, 80, 70), intArrayOf(0, 150, 0, 110, 0, 150), emptyList()),
    FAILED(longArrayOf(0, 45, 70, 45, 70, 90), intArrayOf(0, 220, 0, 220, 0, 255), emptyList()),
}

/** Vibrations for Ultron's states. Android makes them as strong as the user chose for the phone, and gives none when that is off. */
@Singleton
class Haptics @Inject constructor(
    @ApplicationContext context: Context, private val settings: SettingsStore, private val quiet: QuietTimes, private val gate: Gate, private val engine: ChatEngine, @param:MainScope private val scope: CoroutineScope,
) {
    private val motor = context.getSystemService(Vibrator::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)

    fun begin() { scope.launch {
        var before = ChatState()
        engine.state.collect { now -> of(before, now)?.let { feel -> scope.launch { play(feel) } }; before = now }
    } }

    internal fun of(before: ChatState, now: ChatState): Feel? = when {
        now.question != null && before.question == null -> Feel.NEEDS_YES
        now.failed && !before.failed || now.speechError != null && before.speechError == null -> Feel.FAILED
        now.listening && !before.listening -> Feel.LISTENING
        before.working && !now.working && !now.listening && !now.failed && now.reply != null -> Feel.FINISHED
        else -> null
    }

    private suspend fun play(feel: Feel) {
        if (!settings.current().hapticsOn || gate.kids || audio.ringerMode == AudioManager.RINGER_MODE_SILENT || quiet.now()) return
        sample(feel)
    }

    /** For the button in the settings, where the user asked to feel it. */
    fun sample(feel: Feel) {
        if (!motor.hasVibrator()) return
        val kinds = feel.pieces.map { it.first }.toIntArray()
        val effect = if (kinds.isNotEmpty() && motor.areAllPrimitivesSupported(*kinds)) VibrationEffect.startComposition().apply { feel.pieces.forEachIndexed { i, (kind, strength) -> addPrimitive(kind, strength, if (i == 0) 0 else 90) } }.compose()
        else VibrationEffect.createWaveform(feel.times, feel.strengths, -1)
        // Hardware feedback follows the phone's touch strength, and also works from the window over another app.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK))
        else @Suppress("DEPRECATION") motor.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build())
    }
}
